package com.faresblur.core.model

/** Coarse grouping used by the Social Media Protection screen. */
enum class AppGroup { SOCIAL, MESSAGING, VIDEO, BROWSERS }

/**
 * Assumed compatibility **before** a runtime capture probe.
 *
 * The registry never claims FULL support from assumption alone: [SupportLevel.FULL] is
 * only produced at runtime after a successful capture probe.
 */
enum class SupportLevel { FULL, PARTIAL, NONE, UNVERIFIED }

/** What a specific protection mechanism can actually do inside a target app. */
enum class AppCapability {
    /** Visible frames of this app can be read through MediaProjection (subject to probe). */
    SCREEN_FRAME_ANALYSIS,

    /** Video frame sampling applies (streaming players, reels, shorts). */
    VIDEO_FRAME_ANALYSIS,

    /** A full-screen protection shield can be drawn above the app. */
    FULL_SCREEN_COVER,

    /** Detection-localised shield (region derived from the analysed frame). */
    REGION_COVER,

    /** Editable text fields (search boxes) are visible to the accessibility service. */
    SEARCH_FIELD_INSPECTION,

    /** Requests to this app's hosts can be blocked at the DNS layer. */
    DOMAIN_BLOCK,
}

/** Documented, honest reason why a capability is limited or missing. */
enum class AppLimitation {
    /** App may set FLAG_SECURE on some screens, making captured frames black. */
    FLAG_SECURE_POSSIBLE,

    /** No DOM/URL access: content is treated purely as pixels. */
    NO_DOM_ACCESS,

    /** Video may be DRM-protected; protected frames are black in the capture. */
    DRM_PROTECTED_VIDEO,

    /** App hosts its own in-app browser, so page content is not addressable by URL. */
    IN_APP_BROWSER,

    /** DNS filtering cannot see inside this app's content (only its domains). */
    PIXELS_ONLY,

    /** Behaviour must be confirmed on-device with the capture probe. */
    REQUIRES_CAPTURE_PROBE,
}

/**
 * One entry of the compatibility registry.
 *
 * @param packageNames all known package ids (play + regional variants).
 * @param probeRequired true when the effective support level depends on a runtime probe.
 */
data class ProtectedApp(
    val id: String,
    val packageNames: List<String>,
    val group: AppGroup,
    val baseSupportLevel: SupportLevel,
    val capabilities: Set<AppCapability>,
    val limitations: List<AppLimitation>,
    val probeRequired: Boolean = true,
    val defaultEnabled: Boolean = true,
) {
    val primaryPackage: String get() = packageNames.first()
}
