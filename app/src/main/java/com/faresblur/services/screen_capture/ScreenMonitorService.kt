package com.faresblur.services.screen_capture

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.core.content.IntentCompat
import com.faresblur.FaresBlurApp
import com.faresblur.R
import com.faresblur.ai.policy.ProtectAction
import com.faresblur.ai.policy.PolicyDecision
import com.faresblur.ai.policy.ProtectionPolicy
import com.faresblur.blur.ShieldState
import com.faresblur.blur.ShieldStateMachine
import com.faresblur.core.config.ProtectionSettings
import com.faresblur.core.di.ServiceContainer
import com.faresblur.core.model.CaptureProbeResult
import com.faresblur.core.model.CaptureProbeVerdict
import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.ProtectionModule
import com.faresblur.core.model.ServiceState
import com.faresblur.core.registry.ProtectedAppRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * FARES VISION AI — screen monitoring service (MediaProjection).
 *
 * ## Pipeline
 * `VirtualDisplay → ImageReader → (throttle) → 16×16 probe → VisionEngine → ProtectionPolicy
 *  → ShieldStateMachine → accessibility overlay`
 *
 * ## Deliberate design choices
 * * **Nothing is stored.** The frame bitmap is recycled as soon as inference returns.
 * * **Battery first.** Frames are only analysed when (a) the screen is on, (b) the
 *   foreground app is one we can protect, and (c) the adaptive interval has elapsed.
 *   Near-black frames (FLAG_SECURE apps) skip inference entirely.
 * * **Honest failure.** MediaProjection consent can be revoked at any time; when that
 *   happens the service stops, reports `projection_revoked`, notifies the user, and does
 *   not pretend protection is still running.
 * * Capture resolution is halved to cut memory and thermal cost; detection quality is
 *   unaffected because the engine analyses a 64 px / model-sized input anyway.
 */
class ScreenMonitorService : Service() {

    private lateinit var container: ServiceContainer
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var frameHandler: Handler? = null

    private val analysing = AtomicBoolean(false)
    private var lastAnalysisAt = 0L
    private var lastDeviceCheckAt = 0L
    private var lastEventAt = 0L
    private var lastEventCategory: ContentCategory? = null

    private var previousLuma: IntArray? = null
    private var captureWidth = 0
    private var captureHeight = 0

    private val shieldMachine = ShieldStateMachine()
    private var probe: ProbeSession? = null
    private var settings: ProtectionSettings = ProtectionSettings.DEFAULT

    @Volatile
    private var running = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.w(TAG, "MediaProjection stopped by the system or the user")
            val failureNotification = settings.notifyOnFailure
            stopMonitoring(reason = "projection_revoked")
            if (failureNotification) {
                container.notifications.postFailure(getString(R.string.perm_projection_title))
            }
            stopSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        container = (application as FaresBlurApp).container
        settings = container.settings.value
        container.notifications.ensureChannels()
        serviceScope.launch {
            container.settings.collect { latest ->
                settings = latest
                if (!latest.protectionEnabled && running) {
                    Log.i(TAG, "protection disabled in settings, stopping capture")
                    stopMonitoring("disabled_by_user")
                    stopSelf()
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMonitoring("user_stop")
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_PROBE -> {
                val appId = intent.getStringExtra(EXTRA_PROBE_APP_ID)
                startProbe(appId)
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val data = IntentCompat.getParcelableExtra(intent, EXTRA_RESULT_DATA, Intent::class.java)
                if (data == null) {
                    Log.e(TAG, "missing projection consent data")
                    container.runtime.reportLayer(
                        ProtectionModule.SCREEN_MONITORING,
                        ServiceState.PERMISSION_MISSING,
                        reason = "consent_missing",
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }
                startMonitoring(resultCode, data)
                return START_NOT_STICKY
            }

            null -> {
                // Restarted by the system without a consent token: impossible to resume.
                Log.w(TAG, "service restarted without consent token, stopping")
                notifyRestartRequired()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    // ------------------------------------------------------------------ start

    private fun startMonitoring(resultCode: Int, data: Intent) {
        if (running) return

        // Foreground service of type mediaProjection: required before touching MediaProjection.
        startForegroundCompat(buildNotification())

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        if (manager == null) {
            failStart("projection_manager_missing")
            return
        }

        val mediaProjection = runCatching { manager.getMediaProjection(resultCode, data) }
            .getOrElse { error ->
                Log.e(TAG, "getMediaProjection failed", error)
                failStart("get_projection_failed")
                return
            }
        if (mediaProjection == null) {
            failStart("projection_null")
            return
        }

        projection = mediaProjection
        frameHandler = startFrameThread()
        mediaProjection.registerCallback(projectionCallback, frameHandler)

        if (!createCapturePipeline(mediaProjection)) {
            failStart("virtual_display_failed")
            return
        }

        running = true
        container.runtime.setScreenCaptureActive(true)
        container.runtime.reportLayer(
            ProtectionModule.SCREEN_MONITORING,
            ServiceState.HEALTHY,
            detail = "$captureWidth×$captureHeight capture",
        )
        Log.i(TAG, "screen monitoring started (${captureWidth}x$captureHeight)")
    }

    private fun startFrameThread(): Handler {
        val thread = HandlerThread("fares-frames").apply { start() }
        handlerThread = thread
        return Handler(thread.looper)
    }

    private fun createCapturePipeline(mediaProjection: MediaProjection): Boolean {
        val bounds = screenSize()
        captureWidth = (bounds.first / CAPTURE_DIVISOR).coerceAtLeast(MIN_CAPTURE_WIDTH)
        captureHeight = (bounds.second / CAPTURE_DIVISOR).coerceAtLeast(MIN_CAPTURE_WIDTH)
        val densityDpi = resources.displayMetrics.densityDpi

        val reader = runCatching {
            ImageReader.newInstance(captureWidth, captureHeight, android.graphics.PixelFormat.RGBA_8888, 2)
        }.getOrElse { error ->
            Log.e(TAG, "ImageReader creation failed", error)
            return false
        }
        imageReader = reader
        reader.setOnImageAvailableListener({ imageAvailable(it) }, frameHandler)

        val display = runCatching {
            mediaProjection.createVirtualDisplay(
                "faresblur-capture",
                captureWidth,
                captureHeight,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                frameHandler,
            )
        }.getOrElse { error ->
            Log.e(TAG, "createVirtualDisplay failed", error)
            return false
        }
        if (display == null) return false
        virtualDisplay = display
        return true
    }

    private fun failStart(reason: String) {
        Log.e(TAG, "capture failed to start: $reason")
        container.runtime.setScreenCaptureActive(false, reason)
        container.runtime.reportLayer(
            ProtectionModule.SCREEN_MONITORING,
            ServiceState.ERROR,
            reason = reason,
        )
        if (settings.notifyOnFailure) container.notifications.postFailure(reason)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun notifyRestartRequired() {
        container.runtime.setScreenCaptureActive(false, "restart_requires_consent")
        container.notifications.postFailure(getString(R.string.perm_projection_why))
    }

    // ------------------------------------------------------------ frame loop

    private fun imageAvailable(reader: ImageReader) {
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return
        try {
            if (!running) return
            val now = SystemClock.elapsedRealtime()

            if (now - lastDeviceCheckAt > DEVICE_CHECK_INTERVAL_MS) {
                lastDeviceCheckAt = now
                val snapshot = container.deviceConditions.snapshot()
                if (!snapshot.interactive) {
                    container.runtime.setThrottleReason("screen_off")
                    return
                }
                container.runtime.setThrottleReason(snapshot.throttleReason)
            }
            if (!container.deviceConditions.isInteractive()) return

            val foreground = container.runtime.foregroundPackage.value
            if (!shouldMonitor(foreground)) return

            val probeSession = probe
            val interval = if (probeSession != null) {
                PROBE_SAMPLE_INTERVAL_MS
            } else {
                adaptiveInterval(now)
            }
            if (!AdaptiveSampler.shouldAnalyse(lastAnalysisAt, now, interval)) return
            if (!analysing.compareAndSet(false, true)) return
            lastAnalysisAt = now

            val bitmap = convert(image) ?: return
            serviceScope.launch { processFrame(bitmap, foreground, now) }
        } catch (error: Throwable) {
            Log.w(TAG, "frame handling failed", error)
            analysing.set(false)
        } finally {
            runCatching { image.close() }
        }
    }

    private fun adaptiveInterval(now: Long): Long {
        val snapshot = container.deviceConditions.snapshot()
        val lastState = shieldMachine.state()
        return AdaptiveSampler.intervalFor(
            baseIntervalMillis = settings.frameIntervalMillis.toLong(),
            thermalStatus = snapshot.thermalStatus,
            batteryPercent = snapshot.batteryPercent,
            powerSaveMode = snapshot.powerSaveMode,
            batteryGuard = settings.batteryAwareThrottling,
            thermalGuard = settings.thermalThrottling,
            unsafeScene = lastState.isVisible,
        )
    }

    /**
     * Only analyse when it can matter: the foreground app must be one we can protect.
     * When the foreground package is unknown (accessibility disabled) we keep analysing,
     * because dropping to "no protection" silently would be worse than the battery cost.
     */
    private fun shouldMonitor(foregroundPackage: String?): Boolean {
        if (foregroundPackage == null) return true
        if (foregroundPackage == packageName) return false
        if (foregroundPackage == SYSTEM_UI) return false
        val app = ProtectedAppRegistry.appForPackage(foregroundPackage) ?: return false
        if (app.id in settings.disabledAppIds) return false
        return true
    }

    private suspend fun processFrame(bitmap: Bitmap, foregroundPackage: String?, startedAt: Long) {
        try {
            val sample = sampleLuma(bitmap)
            val black = AdaptiveSampler.isNearUniformBlack(sample)
            val delta = AdaptiveSampler.sceneDelta(previousLuma, sample)
            previousLuma = sample

            val probeSession = probe
            if (probeSession != null) {
                probeSession.observe(black)
                if (probeSession.finished) {
                    probe = null
                    val verdict = probeSession.verdict()
                    container.runtime.setScreenCaptureActive(true)
                    serviceScope.launch {
                        container.eventRepository.saveProbe(
                            CaptureProbeResult(
                                appId = probeSession.appId,
                                verdict = verdict,
                                testedAtMillis = System.currentTimeMillis(),
                                blackFrameRatio = probeSession.blackRatio,
                                sampledFrames = probeSession.total,
                            ),
                        )
                        Log.i(TAG, "probe ${probeSession.appId}: $verdict (${probeSession.total} frames)")
                    }
                }
            }

            if (black) {
                // Protected (FLAG_SECURE) or blank content: nothing can be analysed here.
                container.runtime.reportLayer(
                    ProtectionModule.IMAGE_DETECTION,
                    ServiceState.DEGRADED,
                    reason = "frames_protected",
                )
                return
            }

            if (!settings.imageProtectionEnabled && !settings.videoProtectionEnabled) return

            val isVideo = delta > SCENE_CHANGE_THRESHOLD
            val engine = container.visionEngine.get()
            val result = engine.classify(bitmap)
            container.runtime.recordInference(result.inferenceMillis)
            if (result.notes?.startsWith("inference_error") == true) {
                container.runtime.reportLayer(
                    ProtectionModule.AI_CLASSIFICATION,
                    ServiceState.DEGRADED,
                    reason = "inference_error",
                )
            }

            val policy = ProtectionPolicy(settings, result.engine)
            val decision = policy.decide(result)
            val now = SystemClock.elapsedRealtime()
            val shieldState = shieldMachine.update(decision, now)
            applyShield(shieldState, decision, foregroundPackage, isVideo)
            maybeRecordEvent(decision, foregroundPackage, isVideo, now)
        } catch (error: Throwable) {
            Log.w(TAG, "frame processing failed", error)
        } finally {
            analysing.set(false)
            if (!bitmap.isRecycled) bitmap.recycle()
            Log.v(TAG, "frame processed in ${SystemClock.elapsedRealtime() - startedAt} ms")
        }
    }

    private fun applyShield(
        state: ShieldState,
        decision: PolicyDecision,
        foregroundPackage: String?,
        isVideo: Boolean,
    ) {
        val module = if (isVideo) ProtectionModule.VIDEO_DETECTION else ProtectionModule.IMAGE_DETECTION

        if (!state.isVisible) {
            container.overlayBridge.hideShield()
            container.runtime.setShieldVisible(false)
            container.runtime.reportLayer(module, ServiceState.HEALTHY, reason = "monitoring")
            return
        }

        val label = foregroundPackage?.let { appLabelFor(it) } ?: getString(R.string.app_name)
        val shown = container.overlayBridge.showShield(
            state = state,
            appLabel = label,
            intensity = settings.blurIntensity,
            onReveal = {
                val dismissedAt = SystemClock.elapsedRealtime()
                shieldMachine.dismiss(dismissedAt, REVEAL_WINDOW_MS)
                container.overlayBridge.hideShield()
                container.runtime.setShieldVisible(false)
            },
            onDismiss = {
                shieldMachine.dismiss(SystemClock.elapsedRealtime(), SHORT_SUPPRESS_MS)
                container.overlayBridge.hideShield()
                container.runtime.setShieldVisible(false)
            },
        )

        container.runtime.setShieldVisible(shown)
        if (shown) {
            container.runtime.reportLayer(
                module,
                ServiceState.HEALTHY,
                detail = "${decision.category.name} ${decision.confidencePercent}%",
            )
        } else {
            // No overlay: the detection is real but the cover cannot be drawn.
            container.runtime.reportLayer(
                module,
                ServiceState.PERMISSION_MISSING,
                reason = "accessibility_disabled",
            )
            container.notifications.postFailure(getString(R.string.perm_accessibility_why))
        }
    }

    private fun maybeRecordEvent(
        decision: PolicyDecision,
        foregroundPackage: String?,
        isVideo: Boolean,
        now: Long,
    ) {
        if (!decision.shouldProtect) return
        val sameCategory = lastEventCategory == decision.category
        if (sameCategory && now - lastEventAt < EVENT_DEDUPE_MS) return
        lastEventAt = now
        lastEventCategory = decision.category

        val module = if (isVideo) ProtectionModule.VIDEO_DETECTION else ProtectionModule.IMAGE_DETECTION
        val action = when (decision.action) {
            ProtectAction.BLOCK -> "blocked"
            ProtectAction.COVER_REGION -> "region_cover"
            ProtectAction.COVER_FULL -> "full_cover"
            ProtectAction.NONE -> "none"
        }
        serviceScope.launch {
            container.eventRepository.record(
                module = module,
                category = decision.category,
                confidencePercent = decision.confidencePercent,
                appPackage = foregroundPackage,
                action = action,
            )
        }
        if (settings.notifyOnEvents && shieldMachine.state().mode != com.faresblur.blur.ShieldMode.SUPPRESSED) {
            container.notifications.postEvent(
                getString(R.string.notif_event_title),
                getString(R.string.notif_event_text, decision.category.name, "${decision.confidencePercent}%"),
            )
        }
    }

    // ------------------------------------------------------------------ probe

    private fun startProbe(appId: String?) {
        if (appId == null) {
            Log.w(TAG, "probe requested without app id")
            return
        }
        if (!running) {
            Log.w(TAG, "probe requested but capture is not running")
            return
        }
        probe = ProbeSession(appId)
        lastAnalysisAt = 0
        Log.i(TAG, "probe started for $appId")
    }

    private class ProbeSession(val appId: String) {
        var total = 0
            private set
        var blackFrames = 0
            private set
        private val startedAt = SystemClock.elapsedRealtime()

        val blackRatio: Float get() = if (total == 0) 0f else blackFrames.toFloat() / total

        val finished: Boolean
            get() = total >= PROBE_TARGET_FRAMES ||
                SystemClock.elapsedRealtime() - startedAt > PROBE_TIMEOUT_MS

        fun observe(isBlack: Boolean) {
            total++
            if (isBlack) blackFrames++
        }

        fun verdict(): CaptureProbeVerdict = when {
            total < PROBE_MIN_FRAMES -> CaptureProbeVerdict.UNKNOWN
            blackRatio >= PROBE_BLACK_RATIO -> CaptureProbeVerdict.BLOCKED
            else -> CaptureProbeVerdict.CAPTURABLE
        }
    }

    // ------------------------------------------------------------------ stop

    private fun stopMonitoring(reason: String) {
        running = false
        shieldMachine.reset()
        container.overlayBridge.hideShield()
        container.runtime.setShieldVisible(false)

        runCatching { projection?.unregisterCallback(projectionCallback) }
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        virtualDisplay = null
        imageReader = null
        projection = null

        handlerThread?.quitSafely()
        handlerThread = null
        frameHandler = null

        container.runtime.setScreenCaptureActive(false, reason)
        container.notifications.cancelServiceNotification()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        Log.i(TAG, "monitoring stopped: $reason")
    }

    override fun onDestroy() {
        if (running) stopMonitoring("service_destroyed")
        serviceScope.cancel()
        container.runtime.setScreenCaptureActive(false, "service_destroyed")
        super.onDestroy()
    }

    // --------------------------------------------------------------- helpers

    private fun convert(image: Image): Bitmap? = runCatching {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val paddedWidth = image.width + rowPadding / pixelStride

        val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        buffer.rewind()
        padded.copyPixelsFromBuffer(buffer)
        if (paddedWidth != image.width) {
            val cropped = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
            padded.recycle()
            cropped
        } else {
            padded
        }
    }.onFailure { Log.w(TAG, "frame conversion failed", it) }.getOrNull()

    /** 16×16 luma grid: used for scene-change estimation and black-frame (FLAG_SECURE) detection. */
    private fun sampleLuma(bitmap: Bitmap): IntArray {
        val scaled = Bitmap.createScaledBitmap(bitmap, SAMPLE_GRID, SAMPLE_GRID, true)
        val pixels = IntArray(SAMPLE_GRID * SAMPLE_GRID)
        scaled.getPixels(pixels, 0, SAMPLE_GRID, 0, 0, SAMPLE_GRID, SAMPLE_GRID)
        if (scaled !== bitmap) scaled.recycle()
        for (i in pixels.indices) {
            val pixel = pixels[i]
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            pixels[i] = (0.299f * r + 0.587f * g + 0.114f * b).toInt()
        }
        return pixels
    }

    private fun screenSize(): Pair<Int, Int> {
        val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            return bounds.width() to bounds.height()
        }
        val point = android.graphics.Point()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealSize(point)
        return point.x to point.y
    }

    private fun appLabelFor(packageName: String): String = runCatching {
        val info = packageManager.getApplicationInfo(packageName, 0)
        packageManager.getApplicationLabel(info).toString()
    }.getOrDefault(packageName)

    private fun buildNotification(): Notification {
        val foreground = container.runtime.foregroundPackage.value?.let { appLabelFor(it) }
        return container.notifications.buildServiceNotification(
            appLabel = foreground,
            eventsToday = container.runtime.eventsToday.value,
            screenCapture = true,
        )
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val TAG = "ScreenMonitorService"

        const val ACTION_START = "com.faresblur.capture.action.START"
        const val ACTION_STOP = "com.faresblur.capture.action.STOP"
        const val ACTION_PROBE = "com.faresblur.capture.action.PROBE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_PROBE_APP_ID = "probe_app_id"
        const val NOTIFICATION_ID = 4101

        private const val CAPTURE_DIVISOR = 2
        private const val MIN_CAPTURE_WIDTH = 360
        private const val SAMPLE_GRID = 16
        private const val SCENE_CHANGE_THRESHOLD = 0.055f
        private const val DEVICE_CHECK_INTERVAL_MS = 5_000L
        private const val EVENT_DEDUPE_MS = 4_000L
        private const val REVEAL_WINDOW_MS = 10_000L
        private const val SHORT_SUPPRESS_MS = 2_000L
        private const val SYSTEM_UI = "com.android.systemui"

        private const val PROBE_TARGET_FRAMES = 14
        private const val PROBE_MIN_FRAMES = 6
        private const val PROBE_SAMPLE_INTERVAL_MS = 220L
        private const val PROBE_TIMEOUT_MS = 9_000L
        private const val PROBE_BLACK_RATIO = 0.85f

        fun startIntent(context: Context, resultCode: Int, data: Intent): Intent =
            Intent(context, ScreenMonitorService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)

        fun stopIntent(context: Context): Intent =
            Intent(context, ScreenMonitorService::class.java).setAction(ACTION_STOP)

        fun probeIntent(context: Context, appId: String): Intent =
            Intent(context, ScreenMonitorService::class.java)
                .setAction(ACTION_PROBE)
                .putExtra(EXTRA_PROBE_APP_ID, appId)
    }
}
