package ai.faresblur.shield

import android.content.Context
import ai.faresblur.core.BlockCategory
import ai.faresblur.core.BlurLevel
import ai.faresblur.core.ImageSensitivity
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One local block record. [label] is a domain or package name only — never page text, a keyword, or an image. */
internal data class ShieldEvent(
    val atMillis: Long,
    val category: BlockCategory,
    val label: String = "",
)

internal data class ShieldSettings(
    val masterEnabled: Boolean = false,
    val dnsEnabled: Boolean = true,
    val monitorEnabled: Boolean = true,
    val blurEnabled: Boolean = true,
    val blurLevel: BlurLevel = BlurLevel.MEDIUM,
    val imageScanEnabled: Boolean = false,
    val sensitivity: ImageSensitivity = ImageSensitivity.BALANCED,
    val blockedApps: Set<String> = emptySet(),
    val blockedDomains: Set<String> = emptySet(),
    val allowedDomains: Set<String> = emptySet(),
    val blockedKeywords: Set<String> = emptySet(),
    val blockedCount: Long = 0L,
    val events: List<ShieldEvent> = emptyList(),
    val pinHash: String? = null,
    val pinSalt: String? = null,
) {
    val hasPin: Boolean get() = pinHash != null

    companion object { const val MAX_EVENTS = 100 }
}

/**
 * Local-only shield preferences in private SharedPreferences.
 * Nothing here leaves the phone: no account, no server, no analytics.
 */
internal class ShieldStore(context: Context) {
    private val preferences = context.getSharedPreferences("fares_blur_shield", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(load())
    val state = mutable.asStateFlow()
    private val lock = Any()

    fun current(): ShieldSettings = mutable.value

    fun update(change: (ShieldSettings) -> ShieldSettings) {
        synchronized(lock) {
            val next = change(mutable.value)
            if (next == mutable.value) return
            persist(next)
            mutable.value = next
        }
    }

    /** Records one blocked attempt. Identical repeats within a short window are counted once. */
    fun recordBlock(category: BlockCategory, label: String = "") {
        val clean = label.replace(Regex("[\\t\\n\\r]"), " ").trim().take(80)
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val last = mutable.value.events.firstOrNull()
            if (last != null && last.category == category && last.label == clean && now - last.atMillis < 10_000) return
            val event = ShieldEvent(now, category, clean)
            val next = mutable.value.copy(
                blockedCount = mutable.value.blockedCount + 1,
                events = (listOf(event) + mutable.value.events).take(ShieldSettings.MAX_EVENTS),
            )
            persist(next)
            mutable.value = next
        }
    }

    fun clearEvents() = update { it.copy(events = emptyList(), blockedCount = 0L) }

    // -- Optional PIN: salted SHA-256, verified on-device only. ---------------------------------

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        update { it.copy(pinSalt = salt, pinHash = hashPin(salt, pin)) }
    }

    fun clearPin() = update { it.copy(pinSalt = null, pinHash = null) }

    /** True when no PIN is set, so callers can simply ask "may I proceed?". */
    fun verifyPin(pin: String): Boolean {
        val settings = mutable.value
        val salt = settings.pinSalt ?: return true
        val expected = settings.pinHash ?: return true
        return hashPin(salt, pin) == expected
    }

    private fun hashPin(saltHex: String, pin: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest("$saltHex:$pin".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun persist(settings: ShieldSettings) {
        preferences.edit()
            .putBoolean("master_enabled", settings.masterEnabled)
            .putBoolean("dns_enabled", settings.dnsEnabled)
            .putBoolean("monitor_enabled", settings.monitorEnabled)
            .putBoolean("blur_enabled", settings.blurEnabled)
            .putString("blur_level", settings.blurLevel.key)
            .putBoolean("image_scan_enabled", settings.imageScanEnabled)
            .putString("sensitivity", settings.sensitivity.name)
            .putStringSet("blocked_apps", settings.blockedApps)
            .putStringSet("blocked_domains", settings.blockedDomains)
            .putStringSet("allowed_domains", settings.allowedDomains)
            .putStringSet("blocked_keywords", settings.blockedKeywords)
            .putLong("blocked_count", settings.blockedCount)
            .putString("events", settings.events.joinToString("\n") { "${it.atMillis}\t${it.category.name}\t${it.label}" })
            .putString("pin_hash", settings.pinHash)
            .putString("pin_salt", settings.pinSalt)
            .apply()
    }

    private fun load(): ShieldSettings {
        val events = preferences.getString("events", null)?.lineSequence()?.mapNotNull { line ->
            val parts = line.split("\t", limit = 3)
            val at = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            val category = parts.getOrNull(1)?.let { runCatching { BlockCategory.valueOf(it) }.getOrNull() }
                ?: return@mapNotNull null
            ShieldEvent(at, category, parts.getOrNull(2).orEmpty())
        }?.toList() ?: emptyList()
        return ShieldSettings(
            masterEnabled = preferences.getBoolean("master_enabled", false),
            dnsEnabled = preferences.getBoolean("dns_enabled", true),
            monitorEnabled = preferences.getBoolean("monitor_enabled", true),
            blurEnabled = preferences.getBoolean("blur_enabled", true),
            blurLevel = BlurLevel.fromKey(preferences.getString("blur_level", null)),
            imageScanEnabled = preferences.getBoolean("image_scan_enabled", false),
            sensitivity = preferences.getString("sensitivity", null)
                ?.let { runCatching { ImageSensitivity.valueOf(it) }.getOrNull() } ?: ImageSensitivity.BALANCED,
            blockedApps = preferences.getStringSet("blocked_apps", null)?.toSet() ?: emptySet(),
            blockedDomains = preferences.getStringSet("blocked_domains", null)?.toSet() ?: emptySet(),
            allowedDomains = preferences.getStringSet("allowed_domains", null)?.toSet() ?: emptySet(),
            blockedKeywords = preferences.getStringSet("blocked_keywords", null)?.toSet() ?: emptySet(),
            blockedCount = preferences.getLong("blocked_count", 0L),
            events = events,
            pinHash = preferences.getString("pin_hash", null),
            pinSalt = preferences.getString("pin_salt", null),
        )
    }
}
