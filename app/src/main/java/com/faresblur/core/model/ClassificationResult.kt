package com.faresblur.core.model

import kotlin.math.roundToInt

/** Which inference implementation produced a result. Surfaced in the UI on purpose. */
enum class EngineKind {
    /** A TensorFlow Lite model was found in assets and loaded successfully. */
    TFLITE_MODEL,

    /** No trained model is bundled: the deterministic on-device image-analysis baseline ran. */
    HEURISTIC_BASELINE,
}

/**
 * Public description of the active vision engine.
 *
 * @param trainedModel true only when a real trained classifier is loaded. The heuristic
 *   baseline reports false so the UI can never imply model-grade accuracy.
 * @param reason why a model is not active (missing asset, load failure, …).
 */
data class EngineInfo(
    val kind: EngineKind,
    val name: String,
    val inputSize: Int,
    val trainedModel: Boolean,
    val reason: String? = null,
)

/**
 * A single classification.
 *
 * @param confidence probability mass assigned to [category] (0..1). For the heuristic
 *   baseline this value is capped low (see HeuristicSkinEngine) because a hand-written
 *   image heuristic must not masquerade as a trained classifier.
 * @param uncertain true when the engine could not separate the top-2 classes with margin.
 */
data class ClassificationResult(
    val category: ContentCategory,
    val confidence: Float,
    val engine: EngineKind,
    val inferenceMillis: Long,
    val scores: Map<ContentCategory, Float> = emptyMap(),
    val uncertain: Boolean = false,
    val notes: String? = null,
    val region: DetectionRegion? = null,
) {
    val percent: Int get() = (confidence.coerceIn(0f, 1f) * 100f).roundToInt()

    companion object {
        fun safe(engine: EngineKind, millis: Long): ClassificationResult =
            ClassificationResult(ContentCategory.SAFE, 1f, engine, millis)
    }
}
