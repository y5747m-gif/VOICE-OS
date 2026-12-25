package com.faresblur.ai.heuristic

import com.faresblur.core.model.DetectionRegion
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin image analysis used by the fallback vision engine.
 *
 * This is **not** a trained classifier. It is a deterministic, documented feature
 * extractor that measures how much of a frame looks like human skin (combined RGB and
 * YCbCr rules), how contiguous that skin is, how textured it is, and how it is lit.
 * Hand-written rules are then mapped to a *low-confidence* category.
 *
 * It exists so the application is functional and honest when no trained model is bundled,
 * and so the exact same maths can be unit-tested on the JVM.
 */
object SkinAnalyzer {

    const val ANALYSIS_SIZE = 64

    /** Extracted, unit-tested features of one frame. All ratios are 0..1. */
    data class SkinFeatures(
        val skinRatio: Float,
        val largestComponentRatio: Float,
        val skinEdgeDensity: Float,
        val centerSkinRatio: Float,
        val meanSkinLuma: Float,
        val skinColorSpread: Float,
        val skinRegion: DetectionRegion?,
        val pixelCount: Int,
    )

    fun analyze(argb: IntArray, width: Int, height: Int): SkinFeatures {
        if (width <= 0 || height <= 0 || argb.isEmpty()) {
            return SkinFeatures(0f, 0f, 0f, 0f, 0f, 0f, null, 0)
        }
        val total = width * height
        val mask = BooleanArray(total)
        var skinCount = 0

        var lumaSum = 0.0
        var rSum = 0.0
        var gSum = 0.0
        var bSum = 0.0
        var rSq = 0.0
        var gSq = 0.0
        var bSq = 0.0

        // Luma plane kept for edge density.
        val luma = FloatArray(total)

        for (i in 0 until total) {
            val pixel = argb[i]
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            luma[i] = y

            if (isSkin(r, g, b)) {
                mask[i] = true
                skinCount++
                lumaSum += y
                rSum += r; gSum += g; bSum += b
                rSq += r * r; gSq += g * g; bSq += b * b
            }
        }

        val skinRatio = skinCount.toFloat() / total
        val (largest, bounds) = largestComponent(mask, width, height)

        val centerSkinRatio = centerSkinRatio(mask, width, height)
        val skinEdgeDensity = edgeDensity(luma, mask, width, height)

        val meanLuma = if (skinCount == 0) 0f else (lumaSum / skinCount).toFloat()
        val spread = if (skinCount == 0) {
            0f
        } else {
            val n = skinCount.toFloat()
            val meanR = (rSum / n).toFloat()
            val meanG = (gSum / n).toFloat()
            val meanB = (bSum / n).toFloat()
            val varR = max(0.0, rSq / n - (meanR * meanR).toDouble())
            val varG = max(0.0, gSq / n - (meanG * meanG).toDouble())
            val varB = max(0.0, bSq / n - (meanB * meanB).toDouble())
            (sqrt(varR + varG + varB) / 255.0).toFloat().coerceIn(0f, 1f)
        }

        val region = bounds?.let { box ->
            DetectionRegion(
                left = box[0].toFloat() / width,
                top = box[1].toFloat() / height,
                right = (box[2] + 1).toFloat() / width,
                bottom = (box[3] + 1).toFloat() / height,
            )
        }

        return SkinFeatures(
            skinRatio = skinRatio,
            largestComponentRatio = largest.toFloat() / total,
            skinEdgeDensity = skinEdgeDensity,
            centerSkinRatio = centerSkinRatio,
            meanSkinLuma = meanLuma,
            skinColorSpread = spread,
            skinRegion = region,
            pixelCount = total,
        )
    }

    /**
     * Combined gentle-tone rule (Kovac et al.) and YCbCr chroma rule.
     * The YCbCr rule tolerates different lighting; the RGB rule rejects saturated
     * non-skin tones. Both must avoid obvious false positives such as sand or brick,
     * which is why the RGB rule keeps the max-min spread constraint.
     */
    fun isSkin(r: Int, g: Int, b: Int): Boolean {
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val rgbRule = r > 95 && g > 40 && b > 20 &&
            (maxC - minC) > 15 && abs(r - g) > 15 && r > g && r > b

        val cb = 128 - 0.168736 * r - 0.331264 * g + 0.5 * b
        val cr = 128 + 0.5 * r - 0.418688 * g - 0.081312 * b
        val ycbcrRule = cb in 77.0..127.0 && cr in 133.0..173.0

        return rgbRule || ycbcrRule
    }

    /** 4-connected component analysis; iterative so no frame size can blow the stack. */
    private fun largestComponent(mask: BooleanArray, width: Int, height: Int): Pair<Int, IntArray?> {
        val visited = BooleanArray(mask.size)
        val stack = IntArray(mask.size)
        var best = 0
        var bestBounds: IntArray? = null

        for (start in mask.indices) {
            if (!mask[start] || visited[start]) continue
            var top = 0
            stack[top++] = start
            visited[start] = true
            var size = 0
            var minX = width; var maxX = -1; var minY = height; var maxY = -1

            while (top > 0) {
                val index = stack[--top]
                size++
                val x = index % width
                val y = index / width
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y

                if (x > 0) {
                    val n = index - 1
                    if (mask[n] && !visited[n]) { visited[n] = true; stack[top++] = n }
                }
                if (x < width - 1) {
                    val n = index + 1
                    if (mask[n] && !visited[n]) { visited[n] = true; stack[top++] = n }
                }
                if (y > 0) {
                    val n = index - width
                    if (mask[n] && !visited[n]) { visited[n] = true; stack[top++] = n }
                }
                if (y < height - 1) {
                    val n = index + width
                    if (mask[n] && !visited[n]) { visited[n] = true; stack[top++] = n }
                }
            }

            if (size > best) {
                best = size
                bestBounds = intArrayOf(minX, minY, maxX, maxY)
            }
        }
        return best to bestBounds
    }

    private fun centerSkinRatio(mask: BooleanArray, width: Int, height: Int): Float {
        val x0 = (width * 0.2f).toInt()
        val x1 = (width * 0.8f).toInt()
        val y0 = (height * 0.2f).toInt()
        val y1 = (height * 0.8f).toInt()
        var inside = 0
        var skin = 0
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                inside++
                if (mask[y * width + x]) skin++
            }
        }
        return if (inside == 0) 0f else skin.toFloat() / inside
    }

    /** Fraction of skin pixels that sit next to a strong luma discontinuity. */
    private fun edgeDensity(luma: FloatArray, mask: BooleanArray, width: Int, height: Int): Float {
        var skinPixels = 0
        var edgeSkinPixels = 0
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val i = y * width + x
                if (!mask[i]) continue
                skinPixels++
                val dx = abs(luma[i] - luma[i + 1])
                val dy = abs(luma[i] - luma[i + width])
                if (max(dx, dy) > 26f) edgeSkinPixels++
            }
        }
        return if (skinPixels == 0) 0f else edgeSkinPixels.toFloat() / skinPixels
    }
}
