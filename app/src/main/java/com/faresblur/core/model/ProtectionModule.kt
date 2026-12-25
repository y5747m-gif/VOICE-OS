package com.faresblur.core.model

/**
 * The independent protection layers coordinated by
 * [com.faresblur.services.protection_manager.ProtectionServiceManager].
 *
 * Each layer reports its own health, so a single broken layer never makes the whole
 * product look healthy.
 */
enum class ProtectionModule {
    IMAGE_DETECTION,
    VIDEO_DETECTION,
    SCREEN_MONITORING,
    WEBSITE_FILTERING,
    SEARCH_PROTECTION,
    BLUR_OVERLAY,
    AI_CLASSIFICATION;

    /** Layers whose health is driven by a running Android service rather than by config. */
    val isServiceBacked: Boolean
        get() = this == SCREEN_MONITORING || this == WEBSITE_FILTERING || this == BLUR_OVERLAY

    companion object {
        val serviceBacked: List<ProtectionModule> = entries.filter { it.isServiceBacked }
    }
}
