package com.faresblur.ai.heuristic

import com.faresblur.core.model.ContentCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkinAnalyzerTest {

    private val size = SkinAnalyzer.ANALYSIS_SIZE

    private fun solid(color: Int): IntArray = IntArray(size * size) { color }

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun `dark neutral frame has no skin`() {
        val features = SkinAnalyzer.analyze(solid(rgb(16, 20, 28)), size, size)
        assertEquals(0f, features.skinRatio, 0.0001f)
        assertFalse(features.skinRegion?.isUsable == true)
    }

    @Test
    fun `skin tone frame is fully detected`() {
        val features = SkinAnalyzer.analyze(solid(rgb(206, 160, 132)), size, size)
        assertTrue("skin ratio should be high: ${features.skinRatio}", features.skinRatio > 0.95f)
        assertTrue(features.largestComponentRatio > 0.95f)
    }

    @Test
    fun `half covered frame reports roughly half`() {
        val pixels = IntArray(size * size) { index ->
            if (index % size < size / 2) rgb(206, 160, 132) else rgb(20, 24, 34)
        }
        val features = SkinAnalyzer.analyze(pixels, size, size)
        assertTrue(features.skinRatio in 0.4f..0.6f)
    }

    @Test
    fun `scattered skin pixels produce a smaller largest component than total skin`() {
        val pixels = IntArray(size * size) { rgb(20, 24, 34) }
        for (index in 0 until size * size step 3) pixels[index] = rgb(206, 160, 132)
        val features = SkinAnalyzer.analyze(pixels, size, size)
        assertTrue(features.skinRatio > 0.2f)
        assertTrue(features.largestComponentRatio < features.skinRatio)
    }

    @Test
    fun `scorer is deterministic and never claims sexual content`() {
        val features = SkinAnalyzer.analyze(solid(rgb(206, 160, 132)), size, size)
        val first = HeuristicScorer.score(features)
        val second = HeuristicScorer.score(features)
        assertEquals(first.category, second.category)
        assertEquals(first.confidence, second.confidence, 0.0001f)
        assertTrue(first.category != ContentCategory.SEXUAL_CONTENT)
    }

    @Test
    fun `scorer never exceeds its documented confidence cap`() {
        val features = SkinAnalyzer.analyze(solid(rgb(206, 160, 132)), size, size)
        val score = HeuristicScorer.score(features)
        assertTrue(score.confidence <= HeuristicScorer.MAX_CONFIDENCE + 0.0001f)
    }

    @Test
    fun `skin heavy frame is not classified safe`() {
        val features = SkinAnalyzer.analyze(solid(rgb(206, 160, 132)), size, size)
        val score = HeuristicScorer.score(features)
        assertTrue(
            "expected an unsafe category, got ${score.category}",
            score.category != ContentCategory.SAFE,
        )
        assertTrue(score.suspicion > 0.4f)
    }

    @Test
    fun `dark frame is classified safe`() {
        val features = SkinAnalyzer.analyze(solid(rgb(16, 20, 28)), size, size)
        assertEquals(ContentCategory.SAFE, HeuristicScorer.score(features).category)
    }
}
