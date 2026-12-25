package com.faresblur.services.screen_capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveSamplerTest {

    @Test
    fun `nominal conditions keep the user interval`() {
        val interval = AdaptiveSampler.intervalFor(
            baseIntervalMillis = 400,
            thermalStatus = 0,
            batteryPercent = 90,
            powerSaveMode = false,
            batteryGuard = true,
            thermalGuard = true,
        )
        assertEquals(400L, interval)
    }

    @Test
    fun `thermal status stretches the interval`() {
        assertEquals(
            800L,
            AdaptiveSampler.intervalFor(400, 2, 90, false, true, true),
        )
        assertEquals(
            1_200L,
            AdaptiveSampler.intervalFor(400, 3, 90, false, true, true),
        )
        assertEquals(
            1_600L,
            AdaptiveSampler.intervalFor(400, 4, 90, false, true, true),
        )
    }

    @Test
    fun `guards can be disabled`() {
        assertEquals(
            400L,
            AdaptiveSampler.intervalFor(400, 4, 5, true, batteryGuard = false, thermalGuard = false),
        )
    }

    @Test
    fun `power save and low battery slow down sampling`() {
        assertTrue(AdaptiveSampler.intervalFor(400, 0, 50, true, true, true) > 400)
        assertTrue(AdaptiveSampler.intervalFor(400, 0, 8, false, true, true) > 400)
    }

    @Test
    fun `unsafe scenes halve the interval`() {
        assertEquals(
            200L,
            AdaptiveSampler.intervalFor(400, 0, 90, false, true, true, unsafeScene = true),
        )
    }

    @Test
    fun `interval is clamped to sane bounds`() {
        assertEquals(
            AdaptiveSampler.MIN_INTERVAL_MS,
            AdaptiveSampler.intervalFor(10, 0, 100, false, true, true),
        )
        assertTrue(AdaptiveSampler.intervalFor(2_000, 4, 5, true, true, true) <= AdaptiveSampler.MAX_INTERVAL_MS * 4)
    }

    @Test
    fun `shouldAnalyse respects the interval`() {
        assertFalse(AdaptiveSampler.shouldAnalyse(1_000, 1_100, 400))
        assertTrue(AdaptiveSampler.shouldAnalyse(1_000, 1_400, 400))
    }

    @Test
    fun `scene delta is zero for identical frames and high for a big change`() {
        val a = IntArray(64) { 10 }
        val b = IntArray(64) { 10 }
        val c = IntArray(64) { 240 }
        assertEquals(0f, AdaptiveSampler.sceneDelta(a, b), 0.0001f)
        assertTrue(AdaptiveSampler.sceneDelta(a, c) > 0.5f)
        assertEquals(1f, AdaptiveSampler.sceneDelta(null, a), 0.0001f)
    }

    @Test
    fun `uniform black detection mirrors protected frames`() {
        assertTrue(AdaptiveSampler.isNearUniformBlack(IntArray(50) { 0xFF000000.toInt() }))
        assertFalse(AdaptiveSampler.isNearUniformBlack(IntArray(50) { 0xFF88CCFF.toInt() }))
    }
}
