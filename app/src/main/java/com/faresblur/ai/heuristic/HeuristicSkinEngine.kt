package com.faresblur.ai.heuristic

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import com.faresblur.ai.VisionEngine
import com.faresblur.core.model.ClassificationResult
import com.faresblur.core.model.EngineInfo
import com.faresblur.core.model.EngineKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Deterministic on-device baseline used when no trained model is installed.
 *
 * It performs real pixel analysis (never random output) but reports
 * `trainedModel = false` and caps confidence, so the product never overstates accuracy.
 */
class HeuristicSkinEngine(
    private val reason: String = "no trained model bundled",
) : VisionEngine {

    override val info: EngineInfo = EngineInfo(
        kind = EngineKind.HEURISTIC_BASELINE,
        name = "FARES Vision heuristic baseline",
        inputSize = SkinAnalyzer.ANALYSIS_SIZE,
        trainedModel = false,
        reason = reason,
    )

    override suspend fun classify(bitmap: Bitmap): ClassificationResult =
        withContext(Dispatchers.Default) {
            val started = SystemClock.elapsedRealtime()
            try {
                val size = SkinAnalyzer.ANALYSIS_SIZE
                val scaled = Bitmap.createScaledBitmap(bitmap, size, size, true)
                val pixels = IntArray(size * size)
                scaled.getPixels(pixels, 0, size, 0, 0, size, size)
                if (scaled !== bitmap) scaled.recycle()

                val features = SkinAnalyzer.analyze(pixels, size, size)
                val score = HeuristicScorer.score(features)

                ClassificationResult(
                    category = score.category,
                    confidence = score.confidence,
                    engine = EngineKind.HEURISTIC_BASELINE,
                    inferenceMillis = SystemClock.elapsedRealtime() - started,
                    scores = score.scores,
                    uncertain = score.uncertain,
                    notes = score.explanation,
                    region = score.region,
                )
            } catch (error: Throwable) {
                // A frame that cannot be analysed must never crash monitoring.
                Log.w(TAG, "heuristic inference failed", error)
                ClassificationResult.safe(EngineKind.HEURISTIC_BASELINE, SystemClock.elapsedRealtime() - started)
                    .copy(notes = "inference_error")
            }
        }

    override fun close() = Unit

    private companion object {
        const val TAG = "HeuristicSkinEngine"
    }
}
