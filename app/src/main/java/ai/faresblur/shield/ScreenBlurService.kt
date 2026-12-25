package ai.faresblur.shield

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import ai.faresblur.R
import ai.faresblur.core.BlockCategory
import ai.faresblur.core.SkinToneHeuristic

/**
 * The screen-blur guard.
 *
 * With explicit screen-sharing consent (Android asks every time the service is
 * started) this service mirrors the display into a small off-screen buffer,
 * shrinks each frame to a tile of a few kilobytes and keeps only that newest
 * tile in [BlurFrames]. Nothing readable is stored, written to disk or sent
 * anywhere; the tile is overwritten several times a second and dies with the
 * service.
 *
 * Two jobs run off that tile:
 *  - the transparency-free “blur”: [BlurOverlay] stretches the tile back over the
 *    screen whenever a block fires, so the blocked content is unreadable;
 *  - the optional image check: the same tile feeds the coarse skin-tone
 *    heuristic in :core. It is a rough signal, not a nudity classifier, so it
 *    can err in both directions and stays off by default.
 */
class ScreenBlurService : Service() {

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var loop: Thread? = null

    @Volatile private var stopping = false
    @Volatile private var lastAlertAt = 0L
    @Volatile private var lastScanAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val settings = ProtectionManager.store(applicationContext).current()
        if (!settings.masterEnabled || !(settings.blurEnabled || settings.imageScanEnabled)) {
            stopSelf()
            return START_NOT_STICKY
        }
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_DATA)
        }
        if (resultCode == 0 || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundWithNotification()

        val manager = getSystemService(MediaProjectionManager::class.java)
        if (manager == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val created = try {
            manager.getMediaProjection(resultCode, data)
        } catch (_: Exception) {
            null
        }
        if (created == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val mediaProjection: MediaProjection = created
        projection = mediaProjection
        mediaProjection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }, null)

        val metrics = resources.displayMetrics
        val captureWidth = minOf(metrics.widthPixels, MAX_CAPTURE_WIDTH).coerceAtLeast(2)
        val captureHeight = (metrics.heightPixels * captureWidth / metrics.widthPixels).coerceAtLeast(2)
        val imageReader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
        reader = imageReader
        display = mediaProjection.createVirtualDisplay(
            "Fares Blur guard",
            captureWidth,
            captureHeight,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader.surface,
            null,
            null,
        )

        running = true
        loop = Thread({ guardLoop(imageReader) }, "fares-blur-guard").apply { start() }
        return START_STICKY
    }

    override fun onDestroy() {
        stopping = true
        running = false
        loop = null
        BlurFrames.clear()
        runCatching { display?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
        display = null
        reader = null
        projection = null
        super.onDestroy()
    }

    private fun guardLoop(imageReader: ImageReader) {
        while (!stopping) {
            try {
                Thread.sleep(CAPTURE_INTERVAL_MS)
            } catch (_: InterruptedException) {
                break
            }
            if (stopping) break
            val settings = ProtectionManager.store(applicationContext).current()
            if (!settings.masterEnabled || !(settings.blurEnabled || settings.imageScanEnabled)) {
                stopSelf()
                break
            }
            // The overlay itself must never end up in the frozen tile.
            if (BlurOverlay.isShowing()) {
                discardLatest(imageReader)
                continue
            }
            val tile = readTile(imageReader) ?: continue
            var suspicious = false
            val now = System.currentTimeMillis()
            if (settings.imageScanEnabled && now - lastScanAt >= SCAN_INTERVAL_MS) {
                lastScanAt = now
                val pixels = samplePixels(tile)
                suspicious = pixels != null && SkinToneHeuristic.isSuspicious(pixels, settings.sensitivity)
            }
            // The newest tile is what the blur renders, so it is kept while the guard runs.
            BlurFrames.put(tile)
            if (!suspicious) continue
            if (now - lastAlertAt < BLOCK_COOLDOWN_MS) continue
            lastAlertAt = now
            ProtectionManager.store(applicationContext).recordBlock(BlockCategory.IMAGE)
            val leave = {
                val home = Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startActivity(home) }
                true
            }
            if (ProtectionManager.canDrawOverlays(applicationContext)) {
                BlurOverlay.show(
                    context = applicationContext,
                    category = BlockCategory.IMAGE,
                    onBack = leave,
                    onHome = { leave() },
                )
            } else {
                // Without the overlay permission the full-screen block screen is the only cover.
                runCatching {
                    startActivity(
                        Intent(applicationContext, BlockActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra(BlockActivity.EXTRA_CATEGORY, BlockCategory.IMAGE.name),
                    )
                }
            }
        }
    }

    /** Newest frame as a small tile; the full-resolution frame is released right away. */
    private fun readTile(imageReader: ImageReader): Bitmap? {
        val image = try {
            imageReader.acquireLatestImage()
        } catch (_: Exception) {
            null
        } ?: return null
        try {
            val plane = image.planes.firstOrNull() ?: return null
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            if (pixelStride != 4 || rowStride < 4) return null
            val bufferWidth = rowStride / pixelStride
            val bufferHeight = image.height
            if (bufferWidth < 2 || bufferHeight < 2) return null
            val buffer = plane.buffer
            buffer.rewind()
            val full = Bitmap.createBitmap(bufferWidth, bufferHeight, Bitmap.Config.ARGB_8888)
            full.copyPixelsFromBuffer(buffer)
            val width = minOf(bufferWidth, TILE_WIDTH).coerceAtLeast(2)
            val height = (bufferHeight * width / bufferWidth).coerceAtLeast(2)
            val tile = Bitmap.createScaledBitmap(full, width, height, true)
            // createScaledBitmap hands back the same instance when no scaling was needed.
            if (tile !== full) full.recycle()
            return tile
        } catch (_: Exception) {
            return null
        } finally {
            image.close()
        }
    }

    private fun discardLatest(imageReader: ImageReader) {
        try {
            imageReader.acquireLatestImage()?.close()
        } catch (_: Exception) {
            // A frame that cannot be drained is dropped by the reader anyway.
        }
    }

    /** Coarse RGB grid from the tile, used only by the optional image heuristic. */
    private fun samplePixels(tile: Bitmap): IntArray? = try {
        val width = tile.width
        val height = tile.height
        val stepX = maxOf(1, width / SAMPLE_COLUMNS)
        val stepY = maxOf(1, height / SAMPLE_ROWS)
        val all = IntArray(width * height)
        tile.getPixels(all, 0, width, 0, 0, width, height)
        val sampled = ArrayList<Int>((width / stepX + 1) * (height / stepY + 1))
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                sampled += all[y * width + x]
                x += stepX
            }
            y += stepY
        }
        sampled.toIntArray()
    } catch (_: Exception) {
        null
    }

    private fun startForegroundWithNotification() {
        val channelId = "shield_status"
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(
            NotificationChannel(channelId, getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW),
        )
        val text = ProtectionManager.localizedContext(applicationContext)
            .getString(R.string.blur_notification)
        val notification: Notification = Notification.Builder(this, channelId)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        @Volatile internal var running: Boolean = false

        private const val NOTIFICATION_ID = 7910
        private const val EXTRA_RESULT_CODE = "shield_result_code"
        private const val EXTRA_DATA = "shield_projection_data"
        private const val MAX_CAPTURE_WIDTH = 640
        private const val TILE_WIDTH = 320
        private const val SAMPLE_COLUMNS = 90
        private const val SAMPLE_ROWS = 160
        private const val CAPTURE_INTERVAL_MS = 400L
        private const val SCAN_INTERVAL_MS = 2_500L
        private const val BLOCK_COOLDOWN_MS = 12_000L

        fun startIntent(context: Context, resultCode: Int, data: Intent): Intent =
            Intent(context, ScreenBlurService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
    }
}
