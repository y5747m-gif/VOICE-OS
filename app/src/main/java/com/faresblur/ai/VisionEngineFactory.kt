package com.faresblur.ai

import android.content.Context
import android.util.Log
import com.faresblur.ai.heuristic.HeuristicSkinEngine
import com.faresblur.ai.tflite.TfliteVisionEngine

/**
 * Picks the strongest engine that actually works on this device, and reports why.
 *
 * Order:
 *  1. TensorFlow Lite model in `assets/models/` — only if it loads and its labels map onto
 *     the FARES BLUR taxonomy.
 *  2. Heuristic baseline (always available, low confidence, clearly labelled in the UI).
 */
object VisionEngineFactory {

    private const val TAG = "VisionEngineFactory"

    fun create(context: Context): VisionEngine {
        if (!assetExists(context, TfliteVisionEngine.MODEL_ASSET)) {
            Log.i(TAG, "no model asset, using heuristic baseline")
            return HeuristicSkinEngine("no trained model bundled")
        }
        if (!assetExists(context, TfliteVisionEngine.LABELS_ASSET)) {
            Log.w(TAG, "model present but labels.txt missing, using heuristic baseline")
            return HeuristicSkinEngine("labels.txt missing")
        }
        return TfliteVisionEngine.create(context).fold(
            onSuccess = { engine ->
                Log.i(TAG, "loaded TFLite engine ${engine.info.name}")
                engine
            },
            onFailure = { error ->
                Log.w(TAG, "model failed to load, using heuristic baseline", error)
                HeuristicSkinEngine("model load failed: ${error.message ?: error.javaClass.simpleName}")
            },
        )
    }

    fun assetExists(context: Context, path: String): Boolean = runCatching {
        context.assets.open(path).use { }
        true
    }.getOrDefault(false)
}
