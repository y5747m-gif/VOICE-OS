package ai.voiceos.shield

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import ai.voiceos.R
import ai.voiceos.core.BlockCategory
import ai.voiceos.core.SkinToneHeuristic

/**
 * Optional experimental layer: with explicit MediaProjection consent the
 * service samples a downscaled copy of the screen every few seconds and runs
 * the on-device skin-tone heuristic from :core. Frames are analysed in memory
 * and discarded immediately — nothing is saved or sent anywhere.
 *
 * Android shows its own screen-capture indicator while this runs, and the
 * consent token dies with the service, so enabling it again after a reboot
 * or stop asks the user again. The heuristic is coarse: expect both false
 * positives (faces, portraits) and false negatives.
 */
class ScreenScanService : Service() {

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var scanThread: Thread? = null

    @Volatile private var stopping = false
    @Volatile private var lastBlockAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val settings = ProtectionManager.store(applicationContext).current()
        if (!settings.masterEnabled || !settings.imageScanEnabled) {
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

        val manager = getSystemService(MediaProjectionManager::class.java) ?: run {
            stopSelf(); return START_NOT_STICKY
        }
        val mediaProjection = try {
            manager.getMediaProjection(resultCode, data)
        } catch (_: Exception) {
            stopSelf(); return START_NOT_STICKY
        }
        projection = mediaProjection
        mediaProjection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }, null)

        val metrics = resources.displayMetrics
        val captureWidth = minOf(metrics.widthPixels, MAX_CAPTURE_WIDTH)
        val captureHeight = (metrics.heightPixels * captureWidth / metrics.widthPixels).coerceAtLeast(1)
        val imageReader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
        reader = imageReader
        display = mediaProjection.createVirtualDisplay(
            "Fares Blur scan",
            captureWidth,
            captureHeight,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader.surface,
            null,
            null,
        )

        running = true
        scanThread = Thread({ scanLoop(imageReader) }, "shield-image-scan").apply { start() }
        return START_STICKY
    }

    override fun onDestroy() {
        stopping = true
        running = false
        runCatching { display?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
        display = null
        reader = null
        projection = null
        super.onDestroy()
    }

    private fun scanLoop(imageReader: ImageReader) {
        while (!stopping) {
            try {
                Thread.sleep(SCAN_INTERVAL_MS)
            } catch (_: InterruptedException) {
                break
            }
            if (stopping) break
            val settings = ProtectionManager.store(applicationContext).current()
            if (!settings.masterEnabled || !settings.imageScanEnabled) {
                stopSelf()
                break
            }
            if (BlockOverlay.isShowing()) continue
            val pixels = sampleLatestFrame(imageReader) ?: continue
            if (pixels.isEmpty()) continue
            if (!SkinToneHeuristic.isSuspicious(pixels, settings.sensitivity)) continue

            val now = System.currentTimeMillis()
            if (now - lastBlockAt < BLOCK_COOLDOWN_MS) continue
            lastBlockAt = now
            ProtectionManager.store(applicationContext).recordBlock(BlockCategory.IMAGE)
            val goHome = {
                val home = Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startActivity(home) }
                true
            }
            BlockOverlay.show(
                context = applicationContext,
                category = BlockCategory.IMAGE,
                onBack = goHome,
                onHome = goHome,
            )
        }
    }

    /** Samples a coarse RGB grid from the newest frame. The frame itself is discarded. */
    private fun sampleLatestFrame(imageReader: ImageReader): IntArray? {
        val image = try {
            imageReader.acquireLatestImage()
        } catch (_: Exception) {
            null
        } ?: return null
        try {
            val plane = image.planes.firstOrNull() ?: return null
            val buffer = plane.buffer
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            val width = image.width
            val height = image.height
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            if (pixelStride == 0) return null
            val stepX = maxOf(1, width / SAMPLE_COLUMNS)
            val stepY = maxOf(1, height / SAMPLE_ROWS)
            val sampled = ArrayList<Int>((width / stepX) * (height / stepY))
            var y = 0
            while (y < height) {
                var x = 0
                while (x < width) {
                    val offset = y * rowStride + x * pixelStride
                    if (offset + 2 < bytes.size) {
                        val r = bytes[offset].toInt() and 0xFF
                        val g = bytes[offset + 1].toInt() and 0xFF
                        val b = bytes[offset + 2].toInt() and 0xFF
                        sampled += (r shl 16) or (g shl 8) or b
                    }
                    x += stepX
                }
                y += stepY
            }
            return sampled.toIntArray()
        } catch (_: Exception) {
            return null
        } finally {
            image.close()
        }
    }

    private fun startForegroundWithNotification() {
        val channelId = "shield_status"
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(
            NotificationChannel(channelId, "Fares Blur", NotificationManager.IMPORTANCE_LOW),
        )
        val text = ProtectionManager.localizedContext(applicationContext)
            .getString(R.string.shield_scan_notification)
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
        private const val SAMPLE_COLUMNS = 120
        private const val SAMPLE_ROWS = 213
        private const val SCAN_INTERVAL_MS = 2_800L
        private const val BLOCK_COOLDOWN_MS = 12_000L

        fun startIntent(context: Context, resultCode: Int, data: Intent): Intent =
            Intent(context, ScreenScanService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
    }
}
