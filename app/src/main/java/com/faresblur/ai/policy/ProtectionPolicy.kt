package com.faresblur.ai.policy

import com.faresblur.core.config.ProtectionSettings
import com.faresblur.core.config.UncertainBehavior
import com.faresblur.core.model.ClassificationResult
import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.DetectionRegion
import com.faresblur.core.model.EngineKind

/** What the protection layer should do with the current frame. */
enum class ProtectAction { NONE, COVER_REGION, COVER_FULL, BLOCK }

/**
 * @param effectiveThreshold the threshold actually applied after engine scaling.
 * @param engineScaled true when the baseline engine forced a threshold adjustment.
 */
data class PolicyDecision(
    val action: ProtectAction,
    val category: ContentCategory,
    val confidencePercent: Int,
    val effectiveThreshold: Float,
    val engineScaled: Boolean,
    val reason: String,
    val region: DetectionRegion?,
) {
    val shouldProtect: Boolean get() = action != ProtectAction.NONE
}

/**
 * Decides between "cover", "block" and "let it through".
 *
 * ### Engine-aware thresholds (documented behaviour, not a fudge)
 * The heuristic baseline caps its own confidence at [com.faresblur.ai.heuristic.HeuristicScorer.MAX_CONFIDENCE]
 * = 0.62 because hand-written colour rules are not calibrated. Comparing that number
 * against a model-scale threshold such as 0.78 would mean the baseline could never
 * protect anything. Instead the *policy* scales the user's threshold by
 * [HEURISTIC_THRESHOLD_SCALE] when the baseline engine is active, and the UI states that
 * scaling explicitly. Model engines use the user's threshold unchanged.
 */
class ProtectionPolicy(
    private val settings: ProtectionSettings,
    private val engineKind: EngineKind,
) {

    private val engineScale: Float =
        if (engineKind == EngineKind.HEURISTIC_BASELINE) HEURISTIC_THRESHOLD_SCALE else 1f

    fun effectiveThreshold(category: ContentCategory): Float =
        (settings.thresholdFor(category) * engineScale).coerceIn(0.05f, 0.99f)

    fun decide(result: ClassificationResult): PolicyDecision {
        val threshold = effectiveThreshold(result.category)
        val scaled = engineScale != 1f
        val percent = result.percent

        if (result.category.isUnsafe && result.confidence >= threshold) {
            val action = when {
                result.category.severity >= ContentCategory.EXPLICIT_NUDITY.severity -> ProtectAction.BLOCK
                result.region?.isUsable == true -> ProtectAction.COVER_REGION
                else -> ProtectAction.COVER_FULL
            }
            return PolicyDecision(
                action = action,
                category = result.category,
                confidencePercent = percent,
                effectiveThreshold = threshold,
                engineScaled = scaled,
                reason = "threshold_met",
                region = result.region,
            )
        }

        if (result.uncertain) {
            return when (settings.uncertainBehavior) {
                UncertainBehavior.PROTECTIVE_BLUR -> PolicyDecision(
                    action = ProtectAction.COVER_FULL,
                    category = result.category,
                    confidencePercent = percent,
                    effectiveThreshold = threshold,
                    engineScaled = scaled,
                    reason = "uncertain_temporary_cover",
                    region = result.region,
                )

                UncertainBehavior.BLOCK -> PolicyDecision(
                    action = ProtectAction.BLOCK,
                    category = result.category,
                    confidencePercent = percent,
                    effectiveThreshold = threshold,
                    engineScaled = scaled,
                    reason = "uncertain_block",
                    region = result.region,
                )

                UncertainBehavior.ALLOW -> PolicyDecision(
                    action = ProtectAction.NONE,
                    category = result.category,
                    confidencePercent = percent,
                    effectiveThreshold = threshold,
                    engineScaled = scaled,
                    reason = "uncertain_allowed",
                    region = null,
                )
            }
        }

        return PolicyDecision(
            action = ProtectAction.NONE,
            category = result.category,
            confidencePercent = percent,
            effectiveThreshold = threshold,
            engineScaled = scaled,
            reason = "below_threshold",
            region = null,
        )
    }

    companion object {
        /**
         * 0.62 (baseline ceiling) / 0.86 ≈ 0.72 — the baseline needs a scaled gate because
         * its confidence cannot reach model-scale numbers.
         */
        const val HEURISTIC_THRESHOLD_SCALE = 0.72f
    }
}
