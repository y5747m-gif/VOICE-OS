package com.faresblur.services.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.text.InputType
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.faresblur.FaresBlurApp
import com.faresblur.R
import com.faresblur.ai.text.QueryAssessment
import com.faresblur.blur.OverlayController
import com.faresblur.blur.OverlayWindows
import com.faresblur.blur.ShieldState
import com.faresblur.core.config.BlurIntensity
import com.faresblur.core.di.ServiceContainer
import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.ProtectionModule
import com.faresblur.core.model.ServiceState
import com.faresblur.core.registry.ProtectedAppRegistry
import com.faresblur.security.DomainMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Cross-app protection glue.
 *
 * Responsibilities (and nothing beyond them):
 *  1. know which package is in the foreground, so screen monitoring can skip irrelevant apps,
 *  2. inspect **editable, non-password** text fields inside supported browsers to classify
 *     search queries locally (the query is never logged or persisted),
 *  3. try to spot a blocked domain in browser address-bar text and show the blocking notice,
 *  4. own the protection overlays (TYPE_ACCESSIBILITY_OVERLAY).
 *
 * Explicitly **not** done: reading messages, passwords, keystrokes, clipboard, or the full
 * window tree of other apps; `flagRetrieveInteractiveWindows` is not requested.
 */
class FaresAccessibilityService : AccessibilityService(), OverlayController {

    private lateinit var container: ServiceContainer
    private lateinit var windows: OverlayWindows
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var lastSearchInspectionAt = 0L
    private var lastUrlInspectionAt = 0L
    private var lastWarningAt = 0L
    private var lastBlockedDomain: String? = null
    private var lastBlockedAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        container = (application as FaresBlurApp).container
        windows = OverlayWindows(this)
        container.overlayBridge.attach(this)
        container.runtime.setOverlayAvailable(true)
        container.runtime.reportLayer(
            ProtectionModule.SEARCH_PROTECTION,
            if (container.settings.value.searchProtectionEnabled) {
                ServiceState.DEGRADED // accessibility-based search guard is inherently partial
            } else {
                ServiceState.STOPPED
            },
            reason = "accessibility_connected",
        )
        Log.i(TAG, "accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val safeEvent = event ?: return
        val packageName = safeEvent.packageName?.toString() ?: return
        if (packageName == this.packageName) return

        when (safeEvent.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                container.runtime.setForegroundPackage(packageName)
                inspectWindowText(safeEvent, packageName)
            }

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            -> inspectWindowText(safeEvent, packageName)

            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> inspectEditableText(safeEvent, packageName)
            else -> Unit
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        runCatching { windows.clearAll() }
        if (::container.isInitialized) {
            container.overlayBridge.detach(this)
            container.runtime.setOverlayAvailable(false)
            container.runtime.setForegroundPackage(null)
            container.runtime.reportLayer(
                ProtectionModule.SEARCH_PROTECTION,
                ServiceState.STOPPED,
                reason = "accessibility_disconnected",
            )
        }
        scope.cancel()
    }

    // ------------------------------------------------------- search inspection

    private fun inspectEditableText(event: AccessibilityEvent, packageName: String) {
        val settings = container.settings.value
        if (!settings.searchProtectionEnabled) return
        if (packageName !in ProtectedAppRegistry.browserPackages) return

        val now = SystemClock.uptimeMillis()
        if (now - lastSearchInspectionAt < SEARCH_THROTTLE_MS) return

        val node = event.source ?: return
        try {
            if (node.isPassword) return
            if (!node.isEditable) return
            val inputType = node.inputType
            if (inputType and InputType.TYPE_TEXT_VARIATION_PASSWORD != 0) return
            if (inputType and InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD != 0) return

            val text = node.text?.toString()?.trim()
                ?: event.text.joinToString(" ") { it?.toString().orEmpty() }.trim()
            if (text.length < MIN_QUERY_LENGTH || text.length > MAX_QUERY_LENGTH) return

            lastSearchInspectionAt = now
            val assessment = container.queryClassifier.classify(text)
            if (assessment.flagged) {
                // The query text itself is dropped here — only aggregate facts are recorded.
                onUnsafeQuery(packageName, assessment)
            }
        } catch (error: Throwable) {
            Log.w(TAG, "search inspection failed", error)
        } finally {
            @Suppress("DEPRECATION")
            runCatching { node.recycle() }
        }
    }

    private fun onUnsafeQuery(packageName: String, assessment: QueryAssessment) {
        scope.launch {
            container.eventRepository.record(
                module = ProtectionModule.SEARCH_PROTECTION,
                category = if (assessment.risk == com.faresblur.ai.text.QueryRisk.EXPLICIT) {
                    ContentCategory.SEXUAL_CONTENT
                } else {
                    ContentCategory.SUGGESTIVE
                },
                confidencePercent = assessment.percent,
                appPackage = packageName,
                action = "search_warning",
            )
        }

        val now = SystemClock.uptimeMillis()
        if (now - lastWarningAt < WARNING_THROTTLE_MS) return
        lastWarningAt = now

        val label = appLabel(packageName)
        val shown = container.overlayBridge.showSearchWarning(label, assessment.percent)
        if (!shown) Log.w(TAG, "search warning not shown: overlay unavailable")
        if (!shown && container.settings.value.notifyOnEvents) {
            container.notifications.postEvent(
                getString(R.string.shield_search_warning),
                label,
            )
        }
    }

    // ----------------------------------------------------------- URL inspection

    private fun inspectWindowText(event: AccessibilityEvent, packageName: String) {
        if (!container.settings.value.websiteFilteringEnabled) return
        if (packageName !in ProtectedAppRegistry.browserPackages) return

        val now = SystemClock.uptimeMillis()
        if (now - lastUrlInspectionAt < URL_THROTTLE_MS) return

        val blocklist = container.blocklistRepository.current()
        if (blocklist.size == 0) return

        for (text in event.text) {
            val raw = text?.toString() ?: continue
            if (raw.length > MAX_URL_TEXT_LENGTH) continue
            val domain = extractDomain(raw) ?: continue
            val match = blocklist.match(domain) ?: continue

            lastUrlInspectionAt = now
            if (match == lastBlockedDomain && now - lastBlockedAt < DOMAIN_DEDUPE_MS) return
            lastBlockedDomain = match
            lastBlockedAt = now

            val label = appLabel(packageName)
            container.overlayBridge.showBlockedPage(match, label)
            scope.launch {
                container.eventRepository.record(
                    module = ProtectionModule.WEBSITE_FILTERING,
                    category = ContentCategory.SEXUAL_CONTENT,
                    confidencePercent = 100,
                    appPackage = packageName,
                    subject = match,
                    action = "browser_notice",
                )
            }
            return
        }
    }

    private fun extractDomain(text: String): String? {
        val candidate = text.trim()
        val looksLikeUrl = candidate.contains("://") || candidate.startsWith("www.") ||
            URL_SHAPE.matches(candidate.substringBefore('/').lowercase())
        if (!looksLikeUrl) return null
        return DomainMatcher.normalise(candidate)
    }

    // ------------------------------------------------------------- OverlayController

    override fun showShield(
        state: ShieldState,
        appLabel: String,
        intensity: BlurIntensity,
        onReveal: () -> Unit,
        onDismiss: () -> Unit,
    ) {
        windows.showShield(state, appLabel, intensity, onReveal, onDismiss)
    }

    override fun hideShield() = windows.hideShield()

    override fun showBlockedPage(domain: String, appLabel: String) =
        windows.showBlockedPage(domain, appLabel)

    override fun showSearchWarning(appLabel: String, confidencePercent: Int) =
        windows.showSearchWarning(appLabel, confidencePercent)

    override fun hideNotices() = windows.hideNotices()

    override fun clearAll() = windows.clearAll()

    // ------------------------------------------------------------------ helpers

    private fun appLabel(packageName: String): String = runCatching {
        val info = packageManager.getApplicationInfo(packageName, 0)
        packageManager.getApplicationLabel(info).toString()
    }.getOrDefault(packageName)

    private companion object {
        const val TAG = "FaresAccessibility"
        const val SEARCH_THROTTLE_MS = 700L
        const val URL_THROTTLE_MS = 1_500L
        const val WARNING_THROTTLE_MS = 20_000L
        const val DOMAIN_DEDUPE_MS = 60_000L
        const val MIN_QUERY_LENGTH = 3
        const val MAX_QUERY_LENGTH = 200
        const val MAX_URL_TEXT_LENGTH = 2_048
        val URL_SHAPE = Regex("^(www\\.)?[a-z0-9-]+(\\.[a-z0-9-]+)+(\\.[a-z]{2,})?$")
    }
}
