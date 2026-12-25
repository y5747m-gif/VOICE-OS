package com.faresblur.monitoring

import android.content.Context
import com.faresblur.R
import com.faresblur.core.di.ServiceContainer
import com.faresblur.core.model.EngineKind
import com.faresblur.permissions.PermissionManager

/**
 * Settings → Diagnostics.
 *
 * Every line is produced by actually querying the subsystem; there are no hard-coded
 * pass/fail values. A failed check reports the concrete reason.
 */
class DiagnosticsRunner(
    private val context: Context,
    private val container: ServiceContainer,
) {

    data class Result(
        val titleRes: Int,
        val passed: Boolean,
        val detail: String,
    )

    suspend fun run(): List<Result> {
        val results = mutableListOf<Result>()
        val permissions = PermissionManager.state(context)

        results += Result(
            R.string.diag_accessibility,
            permissions.accessibilityEnabled,
            if (permissions.accessibilityEnabled) "enabled" else "disabled — overlays and app awareness unavailable",
        )

        val capture = container.runtime.screenCaptureActive.value
        results += Result(
            R.string.diag_projection,
            capture,
            if (capture) "active" else "not running — tap Start protection and approve the system dialog",
        )

        val vpn = container.runtime.vpnActive.value
        results += Result(
            R.string.diag_vpn,
            vpn,
            if (vpn) {
                "active — ${container.blocklistRepository.current().size} domains"
            } else {
                "inactive — no DNS blocking happening"
            },
        )

        val engineInfo = container.visionEngine.info
        results += Result(
            R.string.diag_engine,
            engineInfo != null,
            when {
                engineInfo == null -> "not initialised"
                engineInfo.kind == EngineKind.TFLITE_MODEL ->
                    "${engineInfo.name}, input ${engineInfo.inputSize}px"

                else ->
                    "${engineInfo.name} (no trained model: ${engineInfo.reason ?: "unknown"})"
            },
        )

        val databaseOk = runCatching { container.eventRepository.countToday() }.isSuccess
        results += Result(
            R.string.diag_database,
            databaseOk,
            if (databaseOk) "readable" else "read failed",
        )

        val overlay = container.overlayBridge.isAttached
        results += Result(
            R.string.diag_overlay,
            overlay,
            if (overlay) "window channel ready" else "accessibility service not connected",
        )

        results += Result(
            R.string.diag_notifications,
            permissions.notificationsGranted,
            if (permissions.notificationsGranted) "granted" else "denied — status updates hidden",
        )

        val now = System.currentTimeMillis()
        container.settingsRepository.update {
            if (results.all { it.passed }) {
                it.copy(lastSelfTestPassedMillis = now)
            } else {
                it.copy(lastSelfTestFailedMillis = now)
            }
        }
        return results
    }
}
