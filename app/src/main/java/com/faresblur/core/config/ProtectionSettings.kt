package com.faresblur.core.config

/** How strongly a detected region is occluded. */
enum class BlurIntensity(val shieldOpacity: Float, val feather: Float) {
    LIGHT(0.80f, 24f),
    MEDIUM(0.92f, 16f),
    STRONG(1f, 0f),
}

/** Preset that seeds the two confidence thresholds. Users can still fine-tune them. */
enum class Sensitivity(val suggestive: Float, val explicit: Float) {
    LOW(0.80f, 0.88f),
    BALANCED(0.68f, 0.78f),
    HIGH(0.55f, 0.66f),
}

/** Behaviour when the classifier cannot separate safe from unsafe with margin. */
enum class UncertainBehavior {
    /** Cover temporarily, remove as soon as the scene resolves (default). */
    PROTECTIVE_BLUR,

    /** Show content; rely on the next frames. */
    ALLOW,

    /** Hard block with a dismissible shield. */
    BLOCK,
}

/**
 * Complete, serialisable protection configuration.
 *
 * Nothing here contains detected content. The custom domain list is the only field that
 * can reveal intent, so it is stored encrypted (see KeystoreCrypto).
 */
data class ProtectionSettings(
    val protectionEnabled: Boolean = false,
    val onboardingCompleted: Boolean = false,

    // Layers
    val imageProtectionEnabled: Boolean = true,
    val videoProtectionEnabled: Boolean = true,
    val websiteFilteringEnabled: Boolean = true,
    val searchProtectionEnabled: Boolean = true,
    val safeSearchEnabled: Boolean = true,

    // Vision AI
    val sensitivity: Sensitivity = Sensitivity.BALANCED,
    val suggestiveThreshold: Float = Sensitivity.BALANCED.suggestive,
    val explicitThreshold: Float = Sensitivity.BALANCED.explicit,
    val uncertainBehavior: UncertainBehavior = UncertainBehavior.PROTECTIVE_BLUR,
    val blurIntensity: BlurIntensity = BlurIntensity.MEDIUM,
    val frameIntervalMillis: Int = 400,
    val batteryAwareThrottling: Boolean = true,
    val thermalThrottling: Boolean = true,

    // Web
    val customBlockedDomains: List<String> = emptyList(),
    val blocklistLastUpdatedMillis: Long = 0L,

    // Apps explicitly disabled by the user (protected app ids)
    val disabledAppIds: Set<String> = emptySet(),

    // Behaviour
    val notifyOnEvents: Boolean = true,
    val notifyOnFailure: Boolean = true,
    val autoStartOnBoot: Boolean = true,
    val historyRetentionDays: Int = 30,
    val languageTag: String = LANGUAGE_SYSTEM,

    // Diagnostics
    val lastSelfTestPassedMillis: Long = 0L,
    val lastSelfTestFailedMillis: Long = 0L,
) {
    /** The category threshold that gates a given classification. */
    fun thresholdFor(category: com.faresblur.core.model.ContentCategory): Float =
        if (category.severity >= com.faresblur.core.model.ContentCategory.EXPLICIT_NUDITY.severity) {
            explicitThreshold
        } else {
            suggestiveThreshold
        }

    companion object {
        const val LANGUAGE_SYSTEM = "system"
        val DEFAULT = ProtectionSettings()
    }
}
