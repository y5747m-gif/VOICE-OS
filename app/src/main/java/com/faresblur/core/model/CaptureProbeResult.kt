package com.faresblur.core.model

/**
 * Outcome of a runtime capture probe.
 *
 * Android gives no API to ask an app "are you capturable?". The only honest way to find
 * out is to look at real frames: if the sampled frames are uniformly black while the app
 * is in the foreground, the app is emitting protected (FLAG_SECURE) content and no
 * pixel-level protection is possible for it.
 */
enum class CaptureProbeVerdict {
    CAPTURABLE,
    BLOCKED,
    UNKNOWN;

    companion object {
        fun fromName(name: String?): CaptureProbeVerdict =
            entries.firstOrNull { it.name == name } ?: UNKNOWN
    }
}

data class CaptureProbeResult(
    val appId: String,
    val verdict: CaptureProbeVerdict,
    val testedAtMillis: Long,
    /** Fraction of sampled frames that were near-uniform black. Diagnostics only. */
    val blackFrameRatio: Float = 0f,
    val sampledFrames: Int = 0,
)

/** Effective support level after folding in what the device actually allowed. */
fun resolveSupportLevel(
    app: ProtectedApp,
    probe: CaptureProbeResult?,
): SupportLevel = when (probe?.verdict) {
    CaptureProbeVerdict.CAPTURABLE -> SupportLevel.PARTIAL
    CaptureProbeVerdict.BLOCKED -> SupportLevel.NONE
    CaptureProbeVerdict.UNKNOWN -> app.baseSupportLevel
    null -> app.baseSupportLevel
}
