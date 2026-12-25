package com.faresblur.core.config

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.faresblur.core.security.KeystoreCrypto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "faresblur_settings",
)

/**
 * Single source of truth for [ProtectionSettings].
 *
 * Plain flags live in Preferences DataStore. The custom domain list (the only field that
 * can reveal what a user is trying to hide from) is stored AES-256-GCM encrypted with an
 * Android Keystore key.
 */
class SettingsRepository(
    private val context: Context,
    private val crypto: KeystoreCrypto = KeystoreCrypto(),
) {

    private val store = context.settingsDataStore

    val settings: Flow<ProtectionSettings> = store.data
        .catch { error ->
            if (error is IOException) {
                Log.e(TAG, "settings read failed, falling back to defaults", error)
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { it.toSettings() }

    suspend fun current(): ProtectionSettings = settings.first()

    suspend fun update(transform: (ProtectionSettings) -> ProtectionSettings) {
        store.edit { prefs ->
            val next = transform(prefs.toSettings()).sanitised()
            prefs.write(next)
        }
    }

    suspend fun setProtectionEnabled(enabled: Boolean) = update { it.copy(protectionEnabled = enabled) }

    suspend fun completeOnboarding() = update { it.copy(onboardingCompleted = true) }

    suspend fun resetOnboarding() = update { it.copy(onboardingCompleted = false) }

    suspend fun setSensitivity(sensitivity: Sensitivity) = update {
        it.copy(
            sensitivity = sensitivity,
            suggestiveThreshold = sensitivity.suggestive,
            explicitThreshold = sensitivity.explicit,
        )
    }

    suspend fun setCustomDomains(domains: List<String>) = update {
        it.copy(customBlockedDomains = domains.distinct().sorted())
    }

    suspend fun setAppEnabled(appId: String, enabled: Boolean) = update { current ->
        val next = current.disabledAppIds.toMutableSet()
        if (enabled) next.remove(appId) else next.add(appId)
        current.copy(disabledAppIds = next)
    }

    suspend fun clearAllLocalData() {
        store.edit { it.clear() }
    }

    // ---------------------------------------------------------------- mapping

    private fun Preferences.toSettings(): ProtectionSettings {
        val defaults = ProtectionSettings.DEFAULT
        return ProtectionSettings(
            protectionEnabled = this[Keys.PROTECTION_ENABLED] ?: defaults.protectionEnabled,
            onboardingCompleted = this[Keys.ONBOARDING_COMPLETED] ?: defaults.onboardingCompleted,
            imageProtectionEnabled = this[Keys.IMAGE_ENABLED] ?: defaults.imageProtectionEnabled,
            videoProtectionEnabled = this[Keys.VIDEO_ENABLED] ?: defaults.videoProtectionEnabled,
            websiteFilteringEnabled = this[Keys.WEB_ENABLED] ?: defaults.websiteFilteringEnabled,
            searchProtectionEnabled = this[Keys.SEARCH_ENABLED] ?: defaults.searchProtectionEnabled,
            safeSearchEnabled = this[Keys.SAFESEARCH_ENABLED] ?: defaults.safeSearchEnabled,
            sensitivity = this[Keys.SENSITIVITY]?.let { runCatching { Sensitivity.valueOf(it) }.getOrNull() }
                ?: defaults.sensitivity,
            suggestiveThreshold = this[Keys.SUGGESTIVE_THRESHOLD] ?: defaults.suggestiveThreshold,
            explicitThreshold = this[Keys.EXPLICIT_THRESHOLD] ?: defaults.explicitThreshold,
            uncertainBehavior = this[Keys.UNCERTAIN_BEHAVIOR]
                ?.let { runCatching { UncertainBehavior.valueOf(it) }.getOrNull() }
                ?: defaults.uncertainBehavior,
            blurIntensity = this[Keys.BLUR_INTENSITY]
                ?.let { runCatching { BlurIntensity.valueOf(it) }.getOrNull() }
                ?: defaults.blurIntensity,
            frameIntervalMillis = this[Keys.FRAME_INTERVAL] ?: defaults.frameIntervalMillis,
            batteryAwareThrottling = this[Keys.BATTERY_THROTTLE] ?: defaults.batteryAwareThrottling,
            thermalThrottling = this[Keys.THERMAL_THROTTLE] ?: defaults.thermalThrottling,
            customBlockedDomains = decryptDomains(this[Keys.CUSTOM_DOMAINS_ENC]),
            blocklistLastUpdatedMillis = this[Keys.BLOCKLIST_UPDATED] ?: 0L,
            disabledAppIds = this[Keys.DISABLED_APPS] ?: emptySet(),
            notifyOnEvents = this[Keys.NOTIFY_EVENTS] ?: defaults.notifyOnEvents,
            notifyOnFailure = this[Keys.NOTIFY_FAILURE] ?: defaults.notifyOnFailure,
            autoStartOnBoot = this[Keys.AUTO_START] ?: defaults.autoStartOnBoot,
            historyRetentionDays = this[Keys.RETENTION_DAYS] ?: defaults.historyRetentionDays,
            languageTag = this[Keys.LANGUAGE] ?: defaults.languageTag,
            lastSelfTestPassedMillis = this[Keys.SELF_TEST_PASS] ?: 0L,
            lastSelfTestFailedMillis = this[Keys.SELF_TEST_FAIL] ?: 0L,
        )
    }

    private fun MutablePreferences.write(value: ProtectionSettings) {
        this[Keys.PROTECTION_ENABLED] = value.protectionEnabled
        this[Keys.ONBOARDING_COMPLETED] = value.onboardingCompleted
        this[Keys.IMAGE_ENABLED] = value.imageProtectionEnabled
        this[Keys.VIDEO_ENABLED] = value.videoProtectionEnabled
        this[Keys.WEB_ENABLED] = value.websiteFilteringEnabled
        this[Keys.SEARCH_ENABLED] = value.searchProtectionEnabled
        this[Keys.SAFESEARCH_ENABLED] = value.safeSearchEnabled
        this[Keys.SENSITIVITY] = value.sensitivity.name
        this[Keys.SUGGESTIVE_THRESHOLD] = value.suggestiveThreshold
        this[Keys.EXPLICIT_THRESHOLD] = value.explicitThreshold
        this[Keys.UNCERTAIN_BEHAVIOR] = value.uncertainBehavior.name
        this[Keys.BLUR_INTENSITY] = value.blurIntensity.name
        this[Keys.FRAME_INTERVAL] = value.frameIntervalMillis
        this[Keys.BATTERY_THROTTLE] = value.batteryAwareThrottling
        this[Keys.THERMAL_THROTTLE] = value.thermalThrottling
        encryptDomains(value.customBlockedDomains)?.let { this[Keys.CUSTOM_DOMAINS_ENC] = it }
        this[Keys.BLOCKLIST_UPDATED] = value.blocklistLastUpdatedMillis
        this[Keys.DISABLED_APPS] = value.disabledAppIds
        this[Keys.NOTIFY_EVENTS] = value.notifyOnEvents
        this[Keys.NOTIFY_FAILURE] = value.notifyOnFailure
        this[Keys.AUTO_START] = value.autoStartOnBoot
        this[Keys.RETENTION_DAYS] = value.historyRetentionDays
        this[Keys.LANGUAGE] = value.languageTag
        this[Keys.SELF_TEST_PASS] = value.lastSelfTestPassedMillis
        this[Keys.SELF_TEST_FAIL] = value.lastSelfTestFailedMillis
    }

    private fun encryptDomains(domains: List<String>): String? {
        if (domains.isEmpty()) return crypto.encrypt("")
        return crypto.encrypt(domains.joinToString("\n"))
    }

    private fun decryptDomains(encoded: String?): List<String> {
        if (encoded.isNullOrBlank()) return emptyList()
        val plain = crypto.decrypt(encoded) ?: return emptyList()
        return plain.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun ProtectionSettings.sanitised(): ProtectionSettings = copy(
        suggestiveThreshold = suggestiveThreshold.coerceIn(0.30f, 0.98f),
        explicitThreshold = explicitThreshold.coerceIn(0.35f, 0.99f),
        frameIntervalMillis = frameIntervalMillis.coerceIn(150, 2_000),
        historyRetentionDays = historyRetentionDays.coerceIn(1, 365),
        customBlockedDomains = customBlockedDomains.distinct().take(MAX_CUSTOM_DOMAINS),
    )

    private object Keys {
        val PROTECTION_ENABLED = booleanPreferencesKey("protection_enabled")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val IMAGE_ENABLED = booleanPreferencesKey("image_enabled")
        val VIDEO_ENABLED = booleanPreferencesKey("video_enabled")
        val WEB_ENABLED = booleanPreferencesKey("web_enabled")
        val SEARCH_ENABLED = booleanPreferencesKey("search_enabled")
        val SAFESEARCH_ENABLED = booleanPreferencesKey("safesearch_enabled")
        val SENSITIVITY = stringPreferencesKey("sensitivity")
        val SUGGESTIVE_THRESHOLD = floatPreferencesKey("suggestive_threshold")
        val EXPLICIT_THRESHOLD = floatPreferencesKey("explicit_threshold")
        val UNCERTAIN_BEHAVIOR = stringPreferencesKey("uncertain_behavior")
        val BLUR_INTENSITY = stringPreferencesKey("blur_intensity")
        val FRAME_INTERVAL = intPreferencesKey("frame_interval_ms")
        val BATTERY_THROTTLE = booleanPreferencesKey("battery_throttle")
        val THERMAL_THROTTLE = booleanPreferencesKey("thermal_throttle")
        val CUSTOM_DOMAINS_ENC = stringPreferencesKey("custom_domains_enc")
        val BLOCKLIST_UPDATED = longPreferencesKey("blocklist_updated_at")
        val DISABLED_APPS = stringSetPreferencesKey("disabled_apps")
        val NOTIFY_EVENTS = booleanPreferencesKey("notify_events")
        val NOTIFY_FAILURE = booleanPreferencesKey("notify_failure")
        val AUTO_START = booleanPreferencesKey("auto_start")
        val RETENTION_DAYS = intPreferencesKey("retention_days")
        val LANGUAGE = stringPreferencesKey("language_tag")
        val SELF_TEST_PASS = longPreferencesKey("self_test_pass_at")
        val SELF_TEST_FAIL = longPreferencesKey("self_test_fail_at")
    }

    private companion object {
        const val TAG = "SettingsRepository"
        const val MAX_CUSTOM_DOMAINS = 5_000
    }
}
