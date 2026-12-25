package com.faresblur.services.protection_manager

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.util.Log
import androidx.core.content.ContextCompat
import com.faresblur.core.di.ServiceContainer
import com.faresblur.core.model.ProtectionModule
import com.faresblur.core.model.ServiceState
import com.faresblur.permissions.PermissionManager
import com.faresblur.services.screen_capture.ScreenMonitorService
import com.faresblur.services.vpn.FaresVpnService

enum class VpnStartResult { STARTED, CONSENT_REQUIRED, DISABLED }

/**
 * Central coordinator for every protection layer.
 *
 * It never assumes a layer is running: after each start/stop it re-reads the *real* state
 * (permissions, service liveness, engine availability) and republishes health, so the
 * dashboard can never show a green light for something that is not operating.
 */
class ProtectionServiceManager(
    private val context: Context,
    private val container: ServiceContainer,
) {

    // ------------------------------------------------------------ screen capture

    /** Must be called while an Activity is in the foreground (MediaProjection consent flow). */
    fun startScreenMonitoring(resultCode: Int, data: Intent) {
        val intent = ScreenMonitorService.startIntent(context, resultCode, data)
        runCatching { ContextCompat.startForegroundService(context, intent) }
            .onFailure { error ->
                Log.e(TAG, "could not start screen monitoring", error)
                container.runtime.reportLayer(
                    ProtectionModule.SCREEN_MONITORING,
                    ServiceState.ERROR,
                    detail = error.javaClass.simpleName,
                    reason = "start_failed",
                )
            }
    }

    fun stopScreenMonitoring() {
        runCatching { context.startService(ScreenMonitorService.stopIntent(context)) }
            .onFailure { Log.w(TAG, "could not stop screen monitoring", it) }
        container.runtime.setScreenCaptureActive(false, "user_stop")
    }

    fun requestCaptureProbe(appId: String) {
        runCatching { context.startService(ScreenMonitorService.probeIntent(context, appId)) }
            .onFailure { Log.w(TAG, "could not start probe", it) }
    }

    val isScreenCaptureActive: Boolean get() = container.runtime.screenCaptureActive.value

    // ---------------------------------------------------------------------- VPN

    fun startWebsiteFiltering(): VpnStartResult {
        if (!container.settings.value.websiteFilteringEnabled) return VpnStartResult.DISABLED
        if (VpnService.prepare(context) != null) return VpnStartResult.CONSENT_REQUIRED

        val intent = Intent(context, FaresVpnService::class.java)
            .setAction(FaresVpnService.ACTION_START)
        runCatching { ContextCompat.startForegroundService(context, intent) }
            .onFailure { error ->
                Log.e(TAG, "could not start DNS filter", error)
                container.runtime.setVpnActive(false, "start_failed")
            }
        return VpnStartResult.STARTED
    }

    fun stopWebsiteFiltering() {
        runCatching { context.startService(FaresVpnService.stopIntent(context)) }
            .onFailure { Log.w(TAG, "could not stop DNS filter", it) }
        container.runtime.setVpnActive(false, "user_stop")
    }

    // ------------------------------------------------------------- lifecycle

    /** Called at process start: restores what can be restored without user interaction. */
    suspend fun restoreAfterProcessStart() {
        refreshPermissionDerivedState()
        val settings = container.settingsRepository.current()
        if (!settings.protectionEnabled) {
            Log.i(TAG, "protection disabled, nothing to restore")
            return
        }
        if (settings.websiteFilteringEnabled && VpnService.prepare(context) == null) {
            startWebsiteFiltering()
        }
        // Screen capture can never be resumed silently: the token is single-use and requires
        // a fresh system consent dialog. We report it instead of pretending it resumed.
        container.runtime.reportLayer(
            ProtectionModule.SCREEN_MONITORING,
            ServiceState.PERMISSION_MISSING,
            reason = "consent_required",
        )
        container.runtime.reportLayer(
            ProtectionModule.IMAGE_DETECTION,
            ServiceState.PERMISSION_MISSING,
            reason = "consent_required",
        )
        container.runtime.reportLayer(
            ProtectionModule.VIDEO_DETECTION,
            ServiceState.PERMISSION_MISSING,
            reason = "consent_required",
        )
    }

    fun stopAll() {
        stopScreenMonitoring()
        stopWebsiteFiltering()
        container.overlayBridge.clearAll()
        container.runtime.reportLayer(
            ProtectionModule.SEARCH_PROTECTION,
            ServiceState.STOPPED,
            reason = "protecting_disabled",
        )
    }

    /** Re-derives permission-dependent layer states from the real system state. */
    fun refreshPermissionDerivedState() {
        val permissions = PermissionManager.state(context)
        if (permissions.accessibilityEnabled) {
            container.runtime.setOverlayAvailable(true)
        } else {
            container.runtime.setOverlayAvailable(false, "accessibility_disabled")
        }
        if (!permissions.notificationsGranted) {
            Log.i(TAG, "notifications not granted: foreground service notification will be hidden")
        }
        if (!container.runtime.screenCaptureActive.value) {
            container.runtime.reportLayer(
                ProtectionModule.BLUR_OVERLAY,
                if (permissions.accessibilityEnabled) ServiceState.DEGRADED else ServiceState.PERMISSION_MISSING,
                reason = if (permissions.accessibilityEnabled) "overlay_standby" else "accessibility_disabled",
            )
        }
    }

    private companion object {
        const val TAG = "ProtectionServiceManager"
    }
}
