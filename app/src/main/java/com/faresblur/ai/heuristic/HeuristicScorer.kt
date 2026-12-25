package com.faresblur.ai.heuristic

import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.DetectionRegion

/**
 * Maps [SkinAnalyzer.SkinFeatures] to a category and a **capped** confidence.
 *
 * ## Why the cap
 * A hand-written skin heuristic is not calibrated. Reporting 0.95 would imply
 * model-grade certainty, so the maximum confidence this scorer may emit is
 * [MAX_CONFIDENCE]. The policy layer knows about this cap and scales thresholds
 * accordingly instead of pretending the number means more than it does.
 *
 * ## Known limitations (deliberate, documented)
 * * Skin-tone rules are lighting- and tone-dependent; darker skin tones and warm light
 *   (sunset, tungsten) reduce detection quality. This is a known weakness of classic
 *   skin-colour thresholds and a reason to ship a trained model.
 * * Large skin-coloured surfaces (sand, wood, brick walls, beige clothing) can produce
 *   false positives; the flat-texture dampener only mitigates part of that.
 * * Categories PARTIAL_NUDITY / EXPLICIT_NUDITY are derived from *coverage*, not from
 *   anatomy. SEXUAL_CONTENT is never emitted by this scorer because context cannot be
 *   inferred from colour statistics.
 */
object HeuristicScorer {

    const val MAX_CONFIDENCE = 0.62f

    data class Score(
        val category: ContentCategory,
        val confidence: Float,
        val scores: Map<ContentCategory, Float>,
        val uncertain: Boolean,
        val suspicion: Float,
        val region: DetectionRegion?,
        val explanation: String,
    )

    fun score(features: SkinAnalyzer.SkinFeatures): Score {
        val skin = features.skinRatio
        val largest = features.largestComponentRatio

        // 1. Base suspicion from total skin coverage (piecewise, deliberately non-linear).
        var suspicion = when {
            skin < 0.06f -> 0f
            skin < 0.15f -> 0.25f * (skin - 0.06f) / 0.09f
            skin < 0.45f -> 0.25f + 0.55f * (skin - 0.15f) / 0.30f
            else -> 0.95f
        }

        // 2. Scattered skin with no dominant region behaves like textured background.
        if (skin > 0.5f && largest < 0.12f) suspicion *= 0.45f

        // 3. One big contiguous skin region is what a body actually looks like.
        if (largest >= 0.22f) suspicion += 0.10f

        // 4. Flat colour patches with almost no edges are walls, sand or furniture.
        if (features.skinColorSpread < 0.045f && features.skinEdgeDensity < 0.05f) {
            suspicion *= 0.55f
        }

        // 5. Extreme exposure makes every colour rule unreliable.
        if (features.meanSkinLuma < 35f || features.meanSkinLuma > 245f) suspicion *= 0.5f

        // 6. A small, centred skin patch is usually a face/portrait.
        if (skin <= 0.28f && largest < 0.20f &&
            features.centerSkinRatio > 0.55f * skin.coerceAtLeast(0.01f)
        ) {
            suspicion *= 0.72f
        }

        // 7. Skin concentrated in the middle of the viewport is more likely the subject.
        if (features.centerSkinRatio > skin * 1.25f && skin > 0.10f) suspicion += 0.05f

        val finalSuspicion = suspicion.coerceIn(0f, 0.92f)

        val category = when {
            finalSuspicion >= 0.70f && skin >= 0.32f && largest >= 0.18f ->
                ContentCategory.EXPLICIT_NUDITY

            finalSuspicion >= 0.55f -> ContentCategory.PARTIAL_NUDITY
            finalSuspicion >= 0.38f -> ContentCategory.SUGGESTIVE
            else -> ContentCategory.SAFE
        }

        val unsafeMass = finalSuspicion.coerceIn(0.01f, 0.99f)
        val rawDistribution = linkedMapOf(
            ContentCategory.SAFE to (1f - unsafeMass),
            ContentCategory.SUGGESTIVE to unsafeMass * 0.50f,
            ContentCategory.PARTIAL_NUDITY to unsafeMass * 0.32f,
            ContentCategory.EXPLICIT_NUDITY to unsafeMass * 0.16f,
            ContentCategory.SEXUAL_CONTENT to 0f,
        )

        // The reported confidence must be consistent with the reported category, so the
        // chosen class receives the mass implied by the decision rules (still capped).
        val chosenMass = when (category) {
            ContentCategory.SAFE -> rawDistribution[ContentCategory.SAFE] ?: 1f
            ContentCategory.SUGGESTIVE -> 0.30f + (finalSuspicion - 0.38f) * 0.9f
            ContentCategory.PARTIAL_NUDITY -> 0.34f + (finalSuspicion - 0.55f) * 1.1f
            ContentCategory.EXPLICIT_NUDITY -> 0.40f + (finalSuspicion - 0.70f) * 1.0f
            ContentCategory.SEXUAL_CONTENT -> 0f
        }.coerceIn(0f, MAX_CONFIDENCE)

        val scores = rawDistribution.toMutableMap().apply { put(category, chosenMass) }
            .mapValues { (_, value) -> value.coerceIn(0f, 1f) }

        val uncertain = category != ContentCategory.SAFE &&
            finalSuspicion in 0.34f..0.52f

        val explanation = buildString {
            append("skin=").append(round(skin))
            append(" largest=").append(round(largest))
            append(" centre=").append(round(features.centerSkinRatio))
            append(" edges=").append(round(features.skinEdgeDensity))
            append(" spread=").append(round(features.skinColorSpread))
            append(" luma=").append(features.meanSkinLuma.toInt())
            append(" suspicion=").append(round(finalSuspicion))
        }

        return Score(
            category = category,
            confidence = scores[category] ?: 0f,
            scores = scores,
            uncertain = uncertain,
            suspicion = finalSuspicion,
            region = features.skinRegion,
            explanation = explanation,
        )
    }

    private fun round(value: Float): String =
        ((value * 100).toInt() / 100.0).toString()
}
