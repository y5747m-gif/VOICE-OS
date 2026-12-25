package com.faresblur.blur

import com.faresblur.ai.policy.PolicyDecision
import com.faresblur.ai.policy.ProtectAction
import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.DetectionRegion

enum class ShieldMode {
    /** Nothing drawn. */
    HIDDEN,

    /** Uncertain content covered temporarily; disappears once the scene resolves. */
    TEMPORARY,

    /** Confirmed detection covered until content becomes safe. */
    ACTIVE,

    /** User chose "reveal"; nothing drawn until the suppression window ends. */
    SUPPRESSED,
}

data class ShieldState(
    val mode: ShieldMode,
    val action: ProtectAction = ProtectAction.NONE,
    val category: ContentCategory = ContentCategory.SAFE,
    val region: DetectionRegion? = null,
    val confidencePercent: Int = 0,
    val changedAtMillis: Long = 0L,
) {
    val isVisible: Boolean get() = mode == ShieldMode.ACTIVE || mode == ShieldMode.TEMPORARY
}

/**
 * Frame-to-shield state machine.
 *
 * Requirements it implements:
 *  * keep the cover while unsafe content is still visible (flicker-free),
 *  * drop it only after the scene has been safe for [safeClearMillis],
 *  * keep a *temporary* cover for uncertain frames instead of flashing content,
 *  * respect a user "reveal" window without disabling protection forever.
 *
 * Pure logic with an injected clock, so it is unit-tested.
 */
class ShieldStateMachine(
    private val holdMillis: Long = 1_200,
    private val safeClearMillis: Long = 550,
) {
    private var lastUnsafeAt: Long = 0
    private var suppressedUntil: Long = 0
    private var lastAction: ProtectAction = ProtectAction.NONE
    private var lastCategory: ContentCategory = ContentCategory.SAFE
    private var lastRegion: DetectionRegion? = null
    private var lastConfidence: Int = 0
    private var mode: ShieldMode = ShieldMode.HIDDEN
    private var modeSince: Long = 0

    fun state(): ShieldState = ShieldState(
        mode = mode,
        action = lastAction,
        category = lastCategory,
        region = lastRegion,
        confidencePercent = lastConfidence,
        changedAtMillis = modeSince,
    )

    /** Feed one policy decision. Returns the state the overlay should render. */
    fun update(decision: PolicyDecision, now: Long): ShieldState {
        if (now < suppressedUntil) {
            return transition(ShieldMode.SUPPRESSED, now)
        }

        if (decision.shouldProtect) {
            lastUnsafeAt = now
            lastAction = decision.action
            lastCategory = decision.category
            lastConfidence = decision.confidencePercent
            // Keep the last usable region while the same detection persists.
            if (decision.region != null) lastRegion = decision.region

            val temporary = decision.reason == "uncertain_temporary_cover"
            return transition(if (temporary) ShieldMode.TEMPORARY else ShieldMode.ACTIVE, now)
        }

        // No protection requested for this frame.
        if (mode == ShieldMode.HIDDEN) return state()

        val elapsedSinceUnsafe = now - lastUnsafeAt
        if (lastUnsafeAt > 0 && elapsedSinceUnsafe < holdMillis) {
            // Hold the existing cover to avoid flicker between frames.
            return state()
        }
        if (elapsedSinceUnsafe < holdMillis + safeClearMillis) {
            return state()
        }

        lastUnsafeAt = 0
        lastRegion = null
        return transition(ShieldMode.HIDDEN, now)
    }

    /** User asked to reveal content for a while. */
    fun dismiss(now: Long, durationMillis: Long = 10_000L): ShieldState {
        suppressedUntil = now + durationMillis
        return transition(ShieldMode.SUPPRESSED, now)
    }

    fun remainingSuppressionMillis(now: Long): Long = (suppressedUntil - now).coerceAtLeast(0L)

    fun reset() {
        lastUnsafeAt = 0
        suppressedUntil = 0
        lastAction = ProtectAction.NONE
        lastCategory = ContentCategory.SAFE
        lastRegion = null
        mode = ShieldMode.HIDDEN
    }

    private fun transition(next: ShieldMode, now: Long): ShieldState {
        if (next != mode) {
            mode = next
            modeSince = now
        }
        return state()
    }
}
