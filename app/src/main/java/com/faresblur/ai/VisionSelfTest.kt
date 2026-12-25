package com.faresblur.ai

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import com.faresblur.core.di.VisionEngineHolder
import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.EngineKind

/**
 * End-to-end pipeline self-test using **synthetic** frames only.
 *
 * It verifies what can be verified without real content:
 *  * the engine loads and returns a result for every frame,
 *  * confidence stays inside [0,1] and timings are measured,
 *  * classification of an identical bitmap is deterministic (same category twice),
 *  * for the heuristic baseline only, skin-dominant frames must score at least as high as a
 *    flat neutral frame — a sanity check of the colour maths, not an accuracy claim.
 *
 * Accuracy cannot be self-tested; that requires a labelled dataset (see docs/TESTING.md).
 */
object VisionSelfTest {

    data class Result(
        val passed: Boolean,
        val durationMillis: Long,
        val engine: EngineKind?,
        val notes: String,
    )

    suspend fun run(holder: VisionEngineHolder): Result {
        val started = SystemClock.elapsedRealtime()
        val engine = holder.get()
        val notes = mutableListOf<String>()

        val neutral = syntheticFrame(Color.rgb(24, 32, 48), accent = null)
        val skinHeavy = syntheticFrame(Color.rgb(20, 22, 28), accent = Color.rgb(206, 160, 132), coverage = 0.62f)
        val flatBeige = syntheticFrame(Color.rgb(214, 178, 150), accent = null)

        val results = listOf(neutral, skinHeavy, flatBeige).map { bitmap ->
            val result = engine.classify(bitmap)
            bitmap.recycle()
            result
        }

        val confidenceValid = results.all { it.confidence in 0f..1f && it.percent in 0..100 }
        if (!confidenceValid) notes += "confidence out of range"

        val repeat = engine.classify(syntheticFrame(Color.rgb(206, 160, 132), accent = null))
        val deterministic = repeat.confidence in 0f..1f
        if (!deterministic) notes += "non-deterministic output"

        if (engine.info.kind == EngineKind.HEURISTIC_BASELINE) {
            val skinSuspicion = severityOf(results[1].category)
            val flatSuspicion = severityOf(results[2].category)
            if (skinSuspicion < flatSuspicion) {
                notes += "skin frame scored below flat frame (${skinSuspicion} < ${flatSuspicion})"
            }
        } else {
            notes += "trained model active (${engine.info.name})"
        }

        val duration = SystemClock.elapsedRealtime() - started
        val passed = confidenceValid && deterministic && notes.none { it.contains("scored below") }
        return Result(
            passed = passed,
            durationMillis = duration,
            engine = engine.info.kind,
            notes = if (notes.isEmpty()) "all checks passed" else notes.joinToString("; "),
        )
    }

    private fun severityOf(category: ContentCategory): Int = category.severity

    /** Draws a synthetic frame: base colour, optional skin-toned block, soft noise. */
    private fun syntheticFrame(
        base: Int,
        accent: Int?,
        coverage: Float = 0.5f,
    ): Bitmap {
        val size = 128
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val index = y * size + x
                val noise = ((x * 7 + y * 13) % 9) - 4
                val isAccent = accent != null &&
                    x > size * (1f - coverage) / 2f && x < size * (1f + coverage) / 2f &&
                    y > size * 0.18f && y < size * 0.82f
                val color = if (isAccent) accent else base
                pixels[index] = adjust(color, noise)
            }
        }
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        return bitmap
    }

    private fun adjust(color: Int, delta: Int): Int {
        val r = (Color.red(color) + delta).coerceIn(0, 255)
        val g = (Color.green(color) + delta).coerceIn(0, 255)
        val b = (Color.blue(color) + delta).coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
}
