package com.faresblur.services.screen_capture

/**
 * Adaptive frame sampling policy.
 *
 * The interval starts from the user setting and is stretched — never shortened — when the
 * device is hot, low on battery or in power-save mode. Additionally, when the classifier is
 * certain about the current scene, sampling slows down; while the scene is unsafe or
 * uncertain it speeds back up so the shield reacts quickly.
 *
 * Pure functions with no Android dependency → unit tested.
 */
object AdaptiveSampler {

    const val MIN_INTERVAL_MS = 150L
    const val MAX_INTERVAL_MS = 2_500L

    /**
     * @param baseIntervalMillis user preference.
     * @param thermalStatus PowerManager thermal status (0 = none).
     * @param batteryPercent 0..100.
     * @param powerSaveMode PowerManager.isPowerSaveMode.
     * @param batteryGuard respect battery/power-save conditions.
     * @param thermalGuard respect thermal status.
     */
    fun intervalFor(
        baseIntervalMillis: Long,
        thermalStatus: Int,
        batteryPercent: Int,
        powerSaveMode: Boolean,
        batteryGuard: Boolean,
        thermalGuard: Boolean,
        unsafeScene: Boolean = false,
    ): Long {
        var interval = baseIntervalMillis.coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS)

        if (thermalGuard) {
            interval = when {
                thermalStatus >= 4 -> interval * 4
                thermalStatus >= 3 -> interval * 3
                thermalStatus >= 2 -> interval * 2
                else -> interval
            }
        }
        if (batteryGuard) {
            when {
                powerSaveMode -> interval = (interval * 2.5).toLong()
                batteryPercent in 0..10 -> interval *= 2
                batteryPercent in 11..20 -> interval = (interval * 1.5).toLong()
            }
        }
        // Never slow down while the screen is showing something unsafe.
        if (unsafeScene) interval = (interval * 0.5).toLong()

        return interval.coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS * 4)
    }

    fun shouldAnalyse(lastAnalysisAtMillis: Long, nowMillis: Long, intervalMillis: Long): Boolean =
        nowMillis - lastAnalysisAtMillis >= intervalMillis

    /** Cheap scene-change estimate on a downscaled luma grid (0.0 = identical). */
    fun sceneDelta(previous: IntArray?, current: IntArray): Float {
        if (previous == null || previous.size != current.size || current.isEmpty()) return 1f
        var diff = 0L
        var count = 0
        for (i in current.indices) {
            diff += kotlin.math.abs(current[i] - previous[i]).toLong()
            count++
        }
        if (count == 0) return 0f
        return (diff.toDouble() / count / 255.0).toFloat().coerceIn(0f, 1f)
    }

    /** True when the frame carries no useful visual information (FLAG_SECURE / screen off). */
    fun isNearUniformBlack(samples: IntArray, threshold: Int = 6): Boolean {
        if (samples.isEmpty()) return true
        var dark = 0
        for (value in samples) {
            val r = (value shr 16) and 0xFF
            val g = (value shr 8) and 0xFF
            val b = value and 0xFF
            if (r <= threshold && g <= threshold && b <= threshold) dark++
        }
        return dark.toFloat() / samples.size > 0.985f
    }
}
