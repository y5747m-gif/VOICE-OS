package ai.faresblur.shield

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import ai.faresblur.core.BlockCategory
import ai.faresblur.core.ShieldDecision
import ai.faresblur.core.ShieldDecider

/**
 * The screen-monitoring layer. Android tells this service which app is in the
 * foreground and (on user-enabled devices) the text of the active window.
 * When a rule matches, [BlurOverlay] freezes and blurs the screen and the
 * BACK/HOME global actions leave the blocked content. Matched page text is
 * inspected in memory and discarded — it is not stored or logged.
 */
class ShieldAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val scanPending = Runnable { scanActiveWindow() }
    private val lastBlockAt = mutableMapOf<String, Long>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        val info = AccessibilityServiceInfo()
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        info.notificationTimeout = 300
        info.canRetrieveWindowContent = true
        setServiceInfo(info)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val shield = ProtectionManager.store(applicationContext)
        val settings = shield.current()
        if (!settings.masterEnabled || !settings.monitorEnabled) return
        val packageName = event?.packageName?.toString() ?: return
        if (packageName == applicationContext.packageName) return
        if (packageName == "com.android.systemui") return

        // Whole-app rule: react on the foreground change itself.
        val appDecision = ShieldDecider.foregroundApp(packageName, settings.blockedApps)
        if (appDecision is ShieldDecision.Block) {
            triggerBlock(appDecision)
            return
        }

        // Text/domain rules are debounced: browsers fire many content events per page.
        handler.removeCallbacks(scanPending)
        handler.postDelayed(scanPending, TEXT_SCAN_DELAY_MS)
    }

    private fun scanActiveWindow() {
        val shield = ProtectionManager.store(applicationContext)
        val settings = shield.current()
        if (!settings.masterEnabled || !settings.monitorEnabled) return
        if (BlurOverlay.isShowing()) return
        val root = rootInActiveWindow ?: return
        val packageName = root.packageName?.toString() ?: return
        if (packageName == applicationContext.packageName) return

        val texts = mutableListOf<String>()
        try {
            collectText(root, texts, intArrayOf(MAX_NODES))
        } catch (_: Exception) {
            // Nodes can be recycled by their owner app mid-traversal; skip this scan.
            return
        }
        val combined = texts.joinToString("\n")
        if (combined.isBlank()) return

        val domainDecision = ShieldDecider.domainInText(combined, settings.blockedDomains, settings.allowedDomains)
        if (domainDecision is ShieldDecision.Block) {
            triggerBlock(domainDecision)
            return
        }
        val textDecision = ShieldDecider.keywordInText(combined, settings.blockedKeywords)
        if (textDecision is ShieldDecision.Block) triggerBlock(textDecision)
    }

    private fun collectText(node: AccessibilityNodeInfo?, out: MutableList<String>, budget: IntArray) {
        if (node == null || budget[0]-- <= 0) return
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { out += it }
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { out += it }
        for (index in 0 until node.childCount) {
            collectText(node.getChild(index), out, budget)
            if (budget[0] <= 0) return
        }
    }

    private fun triggerBlock(decision: ShieldDecision.Block) {
        val key = "${decision.category}:${decision.label}"
        val now = System.currentTimeMillis()
        val last = lastBlockAt[key] ?: 0L
        if (now - last < BLOCK_COOLDOWN_MS) return
        lastBlockAt[key] = now
        if (BlurOverlay.isShowing()) return

        ProtectionManager.store(applicationContext).recordBlock(decision.category, decision.label)
        val shown = BlurOverlay.show(
            context = this,
            category = decision.category,
            windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            onBack = { performGlobalAction(GLOBAL_ACTION_BACK) },
            onHome = { performGlobalAction(GLOBAL_ACTION_HOME) },
        )
        if (!shown) {
            // Fallback where an overlay window cannot be added: open the block screen.
            startActivity(
                android.content.Intent(this, BlockActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(BlockActivity.EXTRA_CATEGORY, decision.category.name),
            )
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacks(scanPending)
        super.onDestroy()
    }

    private companion object {
        const val TEXT_SCAN_DELAY_MS = 700L
        const val BLOCK_COOLDOWN_MS = 4_000L
        const val MAX_NODES = 400
    }
}
