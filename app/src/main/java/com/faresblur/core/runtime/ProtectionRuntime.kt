package com.faresblur.core.runtime

import com.faresblur.core.model.CaptureProbeResult
import com.faresblur.core.model.CaptureProbeVerdict
import com.faresblur.core.model.EngineInfo
import com.faresblur.core.model.ProtectionModule
import com.faresblur.core.model.ServiceHealth
import com.faresblur.core.model.ServiceState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-process truth about what is *currently* running.
 *
 * Every value is written by the component that owns it (services, overlay manager,
 * vision engine) and read by the UI. Nothing self-reports success optimistically: a layer
 * is HEALTHY only after the owning component proved it is operating.
 */
class ProtectionRuntime {

    private val _layers = MutableStateFlow(
        ProtectionModule.entries.associateWith { ServiceHealth.stopped(it) },
    )
    val layers: StateFlow<Map<ProtectionModule, ServiceHealth>> = _layers.asStateFlow()

    private val _foregroundPackage = MutableStateFlow<String?>(null)
    val foregroundPackage: StateFlow<String?> = _foregroundPackage.asStateFlow()

    private val _screenCaptureActive = MutableStateFlow(false)
    val screenCaptureActive: StateFlow<Boolean> = _screenCaptureActive.asStateFlow()

    private val _vpnActive = MutableStateFlow(false)
    val vpnActive: StateFlow<Boolean> = _vpnActive.asStateFlow()

    private val _shieldVisible = MutableStateFlow(false)
    val shieldVisible: StateFlow<Boolean> = _shieldVisible.asStateFlow()

    private val _engineInfo = MutableStateFlow<EngineInfo?>(null)
    val engineInfo: StateFlow<EngineInfo?> = _engineInfo.asStateFlow()

    private val _lastInferenceMillis = MutableStateFlow(0L)
    val lastInferenceMillis: StateFlow<Long> = _lastInferenceMillis.asStateFlow()

    private val _framesAnalysed = MutableStateFlow(0L)
    val framesAnalysed: StateFlow<Long> = _framesAnalysed.asStateFlow()

    private val _eventsToday = MutableStateFlow(0)
    val eventsToday: StateFlow<Int> = _eventsToday.asStateFlow()

    private val _probes = MutableStateFlow<Map<String, CaptureProbeResult>>(emptyMap())
    val probes: StateFlow<Map<String, CaptureProbeResult>> = _probes.asStateFlow()

    private val _throttleReason = MutableStateFlow<String?>(null)

    /** Non-null when adaptive sampling is currently slowed down (battery/thermal). */
    val throttleReason: StateFlow<String?> = _throttleReason.asStateFlow()

    // ------------------------------------------------------------- writers

    fun reportLayer(module: ProtectionModule, health: ServiceHealth) {
        _layers.update { it + (module to health) }
    }

    fun reportLayer(module: ProtectionModule, state: ServiceState, detail: String? = null, reason: String? = null) {
        reportLayer(module, ServiceHealth(module, state, detail, reason))
    }

    fun setForegroundPackage(packageName: String?) {
        if (_foregroundPackage.value != packageName) _foregroundPackage.value = packageName
    }

    fun setScreenCaptureActive(active: Boolean, reason: String? = null) {
        _screenCaptureActive.value = active
        reportLayer(
            ProtectionModule.SCREEN_MONITORING,
            if (active) ServiceState.HEALTHY else ServiceState.STOPPED,
            reason = reason,
        )
        // Image/video layers follow the capture pipeline, they cannot exist without it.
        reportLayer(
            ProtectionModule.IMAGE_DETECTION,
            if (active) ServiceState.HEALTHY else ServiceState.STOPPED,
            reason = reason,
        )
        reportLayer(
            ProtectionModule.VIDEO_DETECTION,
            if (active) ServiceState.HEALTHY else ServiceState.STOPPED,
            reason = reason,
        )
    }

    fun setVpnActive(active: Boolean, reason: String? = null) {
        _vpnActive.value = active
        reportLayer(
            ProtectionModule.WEBSITE_FILTERING,
            if (active) ServiceState.HEALTHY else ServiceState.STOPPED,
            reason = reason,
        )
    }

    fun setShieldVisible(visible: Boolean) {
        _shieldVisible.value = visible
        reportLayer(
            ProtectionModule.BLUR_OVERLAY,
            if (visible) ServiceState.HEALTHY else ServiceState.DEGRADED,
            reason = if (visible) "overlay_active" else "overlay_standby",
        )
    }

    /** Overlay manager availability, independent of whether a shield is currently drawn. */
    fun setOverlayAvailable(available: Boolean, reason: String? = null) {
        reportLayer(
            ProtectionModule.BLUR_OVERLAY,
            if (available) ServiceState.HEALTHY else ServiceState.PERMISSION_MISSING,
            reason = reason ?: if (available) "overlay_ready" else "accessibility_disabled",
        )
    }

    fun setEngineInfo(info: EngineInfo?) {
        _engineInfo.value = info
        reportLayer(
            ProtectionModule.AI_CLASSIFICATION,
            when {
                info == null -> ServiceState.STOPPED
                info.trainedModel -> ServiceState.HEALTHY
                else -> ServiceState.DEGRADED
            },
            reason = info?.let { if (it.trainedModel) "model_active" else "heuristic_baseline" },
        )
    }

    fun recordInference(millis: Long) {
        _lastInferenceMillis.value = millis
        _framesAnalysed.value += 1
    }

    fun setEventsToday(count: Int) {
        _eventsToday.value = count
    }

    fun recordProbe(result: CaptureProbeResult) {
        _probes.update { it + (result.appId to result) }
    }

    fun probeFor(appId: String): CaptureProbeResult? = _probes.value[appId]

    fun probeVerdictFor(appId: String): CaptureProbeVerdict =
        _probes.value[appId]?.verdict ?: CaptureProbeVerdict.UNKNOWN

    fun setThrottleReason(reason: String?) {
        _throttleReason.value = reason
    }

    fun resetAll() {
        _layers.value = ProtectionModule.entries.associateWith { ServiceHealth.stopped(it) }
        _foregroundPackage.value = null
        _screenCaptureActive.value = false
        _vpnActive.value = false
        _shieldVisible.value = false
        _framesAnalysed.value = 0
        _throttleReason.value = null
    }

    /** Number of layers currently operating — drives the dashboard headline. */
    fun operatingLayerCount(): Int = _layers.value.values.count { it.state.isOperating }
}
