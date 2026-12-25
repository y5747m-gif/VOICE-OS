package com.faresblur.ai.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchQueryClassifierTest {

    private val classifier = SearchQueryClassifier()

    @Test
    fun `ordinary queries are safe`() {
        assertFalse(classifier.classify("kotlin coroutines tutorial").flagged)
        assertFalse(classifier.classify("weather in giza").flagged)
        assertFalse(classifier.classify("أخبار اليوم").flagged)
        assertFalse(classifier.classify("").flagged)
    }

    @Test
    fun `explicit queries are flagged`() {
        assertTrue(classifier.classify("free porn videos").flagged)
        assertTrue(classifier.classify("naked girls").flagged)
        assertTrue(classifier.classify("سكس").flagged)
    }

    @Test
    fun `safe context dampens the score`() {
        val raw = classifier.classify("porn")
        val contextual = classifier.classify("how to block porn on my child phone")
        assertTrue(raw.flagged)
        assertTrue(contextual.score < raw.score)
        assertFalse(contextual.flagged)
        assertTrue(contextual.safeContext)
    }

    @Test
    fun `obfuscation does not defeat normalisation`() {
        val variants = listOf("p0rn", "porn!!!", "PORN", "pornn")
        variants.forEach { variant ->
            assertTrue("expected $variant to be normalised", classifier.classify(variant).flagged)
        }
    }

    @Test
    fun `arabic normalisation folds diacritics and alef forms`() {
        val withDiacritics = SearchQueryClassifier.normalise("إِبَاحِيَّة")
        assertEquals("اباحيه", withDiacritics)
        assertTrue(classifier.classify("صور إباحية").flagged)
    }

    @Test
    fun `classification is deterministic`() {
        val first = classifier.classify("nude pictures")
        val second = classifier.classify("nude pictures")
        assertEquals(first.score, second.score, 0.0001f)
        assertEquals(first.risk, second.risk)
    }

    @Test
    fun `single weak term alone stays below the block decision`() {
        // "sexy" alone is a 0.5-weight term → saturating score below the default threshold.
        val assessment = classifier.classify("sexy")
        assertFalse(assessment.flagged)
        assertTrue(assessment.score > 0f)
    }
}
