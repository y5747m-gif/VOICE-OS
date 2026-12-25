package com.faresblur.blur

import com.faresblur.core.config.BlurIntensity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Implemented by the accessibility service, which is the only component allowed to draw
 * over other apps (TYPE_ACCESSIBILITY_OVERLAY).
 */
interface OverlayController {
    fun showShield(
        state: ShieldState,
        appLabel: String,
        intensity: BlurIntensity,
        onReveal: () -> Unit,
        onDismiss: () -> Unit,
    )

    fun hideShield()

    fun showBlockedPage(domain: String, appLabel: String)

    fun showSearchWarning(appLabel: String, confidencePercent: Int)

    fun hideNotices()

    fun clearAll()
}

/**
 * Decouples the producers of protection (screen monitoring, DNS filter, search guard) from
 * the single consumer (the accessibility overlay).
 *
 * If the accessibility service is not enabled, [available] is false and producers report a
 * degraded layer instead of silently pretending a shield was drawn.
 */
class OverlayBridge {

    private val _available = MutableStateFlow(false)
    val available: StateFlow<Boolean> = _available.asStateFlow()

    @Volatile
    private var controller: OverlayController? = null

    fun attach(controller: OverlayController) {
        this.controller = controller
        _available.value = true
    }

    fun detach(controller: OverlayController) {
        if (this.controller === controller) {
            this.controller = null
            _available.value = false
        }
    }

    val isAttached: Boolean get() = controller != null

    fun showShield(
        state: ShieldState,
        appLabel: String,
        intensity: BlurIntensity,
        onReveal: () -> Unit,
        onDismiss: () -> Unit,
    ): Boolean {
        val target = controller ?: return false
        target.showShield(state, appLabel, intensity, onReveal, onDismiss)
        return true
    }

    fun hideShield() {
        controller?.hideShield()
    }

    fun showBlockedPage(domain: String, appLabel: String): Boolean {
        val target = controller ?: return false
        target.showBlockedPage(domain, appLabel)
        return true
    }

    fun showSearchWarning(appLabel: String, confidencePercent: Int): Boolean {
        val target = controller ?: return false
        target.showSearchWarning(appLabel, confidencePercent)
        return true
    }

    fun hideNotices() {
        controller?.hideNotices()
    }

    fun clearAll() {
        controller?.clearAll()
    }
}
