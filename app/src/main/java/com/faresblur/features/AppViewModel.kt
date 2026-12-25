package com.faresblur.features

import android.app.Application
import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.faresblur.FaresBlurApp
import com.faresblur.R
import com.faresblur.core.config.BlurIntensity
import com.faresblur.core.config.ProtectionSettings
import com.faresblur.core.config.Sensitivity
import com.faresblur.core.config.UncertainBehavior
import com.faresblur.core.model.EngineInfo
import com.faresblur.core.model.ServiceHealth
import com.faresblur.core.model.ProtectionModule
import com.faresblur.database.EventSummary
import com.faresblur.database.ProtectionEventEntity
import com.faresblur.monitoring.DiagnosticsRunner
import com.faresblur.network.BlocklistUpdateWorker
import com.faresblur.permissions.PermissionManager
import com.faresblur.security.DomainMatcher
import com.faresblur.services.protection_manager.VpnStartResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Application-level view model.
 *
 * FARES BLUR has one continuous protection state machine, so the UI layer uses a single
 * view model (MVVM) instead of duplicating that state per screen. Screens stay stateless and
 * receive plain data + lambdas; every value here is either a runtime truth or a persisted
 * setting — nothing is fabricated for display.
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as FaresBlurApp
    private val container = app.container
    private val runtime = container.runtime
    private val manager = container.protectionManager
    private val settingsRepository = container.settingsRepository
    private val eventRepository = container.eventRepository

    // ------------------------------------------------------------- observed state
    val settings: StateFlow<ProtectionSettings> = container.settings
    val layers: StateFlow<Map<ProtectionModule, ServiceHealth>> = runtime.layers
    val engineInfo: StateFlow<EngineInfo?> = runtime.engineInfo
    val screenCaptureActive: StateFlow<Boolean> = runtime.screenCaptureActive
    val vpnActive: StateFlow<Boolean> = runtime.vpnActive
    val shieldVisible: StateFlow<Boolean> = runtime.shieldVisible
    val eventsToday: StateFlow<Int> = runtime.eventsToday
    val framesAnalysed: StateFlow<Long> = runtime.framesAnalysed
    val lastInferenceMillis: StateFlow<Long> = runtime.lastInferenceMillis
    val foregroundPackage: StateFlow<String?> = runtime.foregroundPackage
    val throttleReason: StateFlow<String?> = runtime.throttleReason
    val overlayAvailable: StateFlow<Boolean> = container.overlayBridge.available
    val probes = runtime.probes

    val recentEvents: StateFlow<List<ProtectionEventEntity>> =
        eventRepository.recentEvents(30).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalEvents: StateFlow<Int> =
        eventRepository.totalCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _summary = MutableStateFlow(EventSummary())
    val summary: StateFlow<EventSummary> = _summary

    private val _permissions = MutableStateFlow(PermissionManager.state(app))
    val permissions: StateFlow<PermissionManager.PermissionState> = _permissions

    private val _installedPackages = MutableStateFlow<Set<String>>(emptySet())
    val installedPackages: StateFlow<Set<String>> = _installedPackages

    private val _blocklistSize = MutableStateFlow(0)
    val blocklistSize: StateFlow<Int> = _blocklistSize

    private val _diagnostics = MutableStateFlow<List<DiagnosticsRunner.Result>>(emptyList())
    val diagnostics: StateFlow<List<DiagnosticsRunner.Result>> = _diagnostics

    private val _diagnosticsRunning = MutableStateFlow(false)
    val diagnosticsRunning: StateFlow<Boolean> = _diagnosticsRunning

    /** Incremented when the UI must open the MediaProjection consent dialog. */
    private val _captureRequest = MutableStateFlow(0)
    val captureRequest: StateFlow<Int> = _captureRequest

    /** Incremented when the UI must open the VPN consent dialog. */
    private val _vpnRequest = MutableStateFlow(0)
    val vpnRequest: StateFlow<Int> = _vpnRequest

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _selfTestResult = MutableStateFlow<Pair<Boolean, Long>?>(null)
    val selfTestResult: StateFlow<Pair<Boolean, Long>?> = _selfTestResult

    init {
        refreshSnapshot()
        viewModelScope.launch {
            eventRepository.totalToday().collect { count ->
                runtime.setEventsToday(count)
            }
        }
        viewModelScope.launch {
            container.blocklistRepository.blocklist.collect { list ->
                _blocklistSize.value = list.size
            }
        }
    }

    fun refreshSnapshot() {
        _permissions.value = PermissionManager.state(app)
        _summary.value = EventSummary()
        viewModelScope.launch {
            _summary.value = eventRepository.summary()
            _blocklistSize.value = container.blocklistRepository.ensureLoaded().size
            _installedPackages.value = queryInstalledPackages()
            manager.refreshPermissionDerivedState()
        }
    }

    // -------------------------------------------------------------- protection

    fun requestCapturePermission() {
        _captureRequest.value = _captureRequest.value + 1
    }

    fun onCaptureConsentResult(resultCode: Int, data: Intent?) {
        if (data == null || resultCode != android.app.Activity.RESULT_OK) {
            _messages.tryEmit(app.getString(R.string.perm_projection_why))
            return
        }
        viewModelScope.launch {
            settingsRepository.setProtectionEnabled(true)
            manager.startScreenMonitoring(resultCode, data)
            startWebsiteFilteringIfPossible()
            refreshSnapshot()
        }
    }

    fun startProtectionWithoutCapture() {
        viewModelScope.launch {
            settingsRepository.setProtectionEnabled(true)
            startWebsiteFilteringIfPossible()
            refreshSnapshot()
        }
    }

    fun stopProtection() {
        viewModelScope.launch {
            settingsRepository.setProtectionEnabled(false)
            manager.stopAll()
            refreshSnapshot()
        }
    }

    private fun startWebsiteFilteringIfPossible() {
        when (manager.startWebsiteFiltering()) {
            VpnStartResult.CONSENT_REQUIRED -> _vpnRequest.value = _vpnRequest.value + 1
            VpnStartResult.STARTED -> Unit
            VpnStartResult.DISABLED -> _messages.tryEmit(app.getString(R.string.web_vpn_inactive))
        }
    }

    fun onVpnConsentResult(granted: Boolean) {
        if (!granted) {
            _messages.tryEmit(app.getString(R.string.perm_vpn_why))
            return
        }
        manager.startWebsiteFiltering()
        refreshSnapshot()
    }

    fun toggleVpn(enabled: Boolean) {
        if (enabled) startWebsiteFilteringIfPossible() else manager.stopWebsiteFiltering()
    }

    fun runProbe(appId: String) {
        manager.requestCaptureProbe(appId)
        _messages.tryEmit(app.getString(R.string.social_probe_running))
    }

    // ---------------------------------------------------------------- settings

    fun updateSettings(transform: (ProtectionSettings) -> ProtectionSettings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun setSensitivity(sensitivity: Sensitivity) {
        viewModelScope.launch { settingsRepository.setSensitivity(sensitivity) }
    }

    fun setBlurIntensity(intensity: BlurIntensity) = updateSettings { it.copy(blurIntensity = intensity) }

    fun setUncertainBehavior(behavior: UncertainBehavior) =
        updateSettings { it.copy(uncertainBehavior = behavior) }

    fun setSuggestiveThreshold(value: Float) =
        updateSettings { it.copy(suggestiveThreshold = value.coerceIn(0.3f, 0.98f)) }

    fun setExplicitThreshold(value: Float) =
        updateSettings { it.copy(explicitThreshold = value.coerceIn(0.35f, 0.99f)) }

    fun setFrameInterval(value: Int) =
        updateSettings { it.copy(frameIntervalMillis = value.coerceIn(150, 2_000)) }

    fun setRetentionDays(days: Int) =
        updateSettings { it.copy(historyRetentionDays = days.coerceIn(1, 365)) }

    fun setAppEnabled(appId: String, enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAppEnabled(appId, enabled) }
    }

    fun addCustomDomain(input: String): Boolean {
        val normalised = DomainMatcher.normalise(input)
        if (normalised == null || !DomainMatcher.isValidDomain(normalised)) {
            _messages.tryEmit(app.getString(R.string.web_invalid_domain))
            return false
        }
        viewModelScope.launch {
            val current = settingsRepository.current().customBlockedDomains
            if (current.contains(normalised)) {
                _messages.tryEmit(app.getString(R.string.web_invalid_domain))
                return@launch
            }
            val updated = current + normalised
            settingsRepository.setCustomDomains(updated)
            container.blocklistRepository.applyCustomDomains(updated)
        }
        return true
    }

    fun removeCustomDomain(domain: String) {
        viewModelScope.launch {
            val updated = settingsRepository.current().customBlockedDomains - domain
            settingsRepository.setCustomDomains(updated)
            container.blocklistRepository.applyCustomDomains(updated)
        }
    }

    fun updateBlocklist() {
        BlocklistUpdateWorker.runNow(app)
        _messages.tryEmit(app.getString(R.string.web_updating))
    }

    fun setLanguage(tag: String) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(languageTag = tag) }
            val locales = if (tag == ProtectionSettings.LANGUAGE_SYSTEM) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(tag)
            }
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch { settingsRepository.completeOnboarding() }
    }

    fun resetOnboarding() {
        viewModelScope.launch { settingsRepository.resetOnboarding() }
    }

    fun openNotificationSettings() {
        runCatching { app.startActivity(PermissionManager.notificationSettingsIntent(app)) }
    }

    fun requestBatteryExemption() {
        runCatching { app.startActivity(PermissionManager.batteryOptimisationIntent(app)) }
            .onFailure {
                runCatching { app.startActivity(PermissionManager.batterySettingsIntent()) }
            }
    }

    fun openAccessibilitySettings() {
        runCatching { app.startActivity(PermissionManager.accessibilitySettingsIntent()) }
    }

    fun openPrivateDnsSettings() {
        runCatching { app.startActivity(PermissionManager.privateDnsSettingsIntent()) }
    }

    // -------------------------------------------------------------- maintenance

    fun runDiagnostics() {
        if (_diagnosticsRunning.value) return
        _diagnosticsRunning.value = true
        viewModelScope.launch {
            _diagnostics.value = DiagnosticsRunner(app, container).run()
            _permissions.value = PermissionManager.state(app)
            _diagnosticsRunning.value = false
        }
    }

    fun runSelfTest() {
        viewModelScope.launch {
            val started = System.currentTimeMillis()
            val result = com.faresblur.ai.VisionSelfTest.run(container.visionEngine)
            _selfTestResult.value = result.passed to (System.currentTimeMillis() - started)
            settingsRepository.update {
                if (result.passed) it.copy(lastSelfTestPassedMillis = started)
                else it.copy(lastSelfTestFailedMillis = started)
            }
            _messages.tryEmit(
                app.getString(
                    R.string.ai_calibration_result,
                    if (result.passed) app.getString(R.string.ai_calibration_pass)
                    else app.getString(R.string.ai_calibration_fail),
                    result.durationMillis,
                ),
            )
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            eventRepository.clearAll()
            _summary.value = eventRepository.summary()
            _messages.tryEmit(app.getString(R.string.history_cleared))
        }
    }

    fun deleteAllLocalData() {
        viewModelScope.launch {
            manager.stopAll()
            eventRepository.clearAll()
            eventRepository.clearProbes()
            settingsRepository.clearAllLocalData()
            container.blocklistRepository.applyCustomDomains(emptyList())
            _summary.value = eventRepository.summary()
            _messages.tryEmit(app.getString(R.string.history_cleared))
            refreshSnapshot()
        }
    }

    private fun queryInstalledPackages(): Set<String> = runCatching {
        com.faresblur.core.registry.ProtectedAppRegistry.apps
            .flatMap { it.packageNames }
            .filter { pkg ->
                runCatching { app.packageManager.getPackageInfo(pkg, 0) }.isSuccess
            }
            .toSet()
    }.getOrDefault(emptySet())
}
