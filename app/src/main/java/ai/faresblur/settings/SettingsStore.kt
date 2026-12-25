package ai.faresblur.settings

import android.content.Context
import android.content.res.Configuration
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class AppLanguage(val key: String, val locale: Locale) {
    ARABIC("ar-EG", Locale.forLanguageTag("ar-EG")),
    ENGLISH("en-US", Locale.US),
}

internal enum class Appearance(val key: String) { DARK("dark"), LIGHT("light"), SYSTEM("system") }

/**
 * Interface font choices backed by pan-device Android system families, so the
 * picker works offline with no bundled font files.
 */
internal enum class AppFont(val key: String, val familyName: String) {
    MODERN("modern", "sans-serif"),
    BOLD("bold", "sans-serif-black"),
    LIGHT("light", "sans-serif-light"),
    CONDENSED("condensed", "sans-serif-condensed"),
    SERIF("serif", "serif"),
    MONO("mono", "monospace"),
}

internal data class UserSettings(
    val language: AppLanguage = AppLanguage.ARABIC,
    val appearance: Appearance = Appearance.DARK,
    val font: AppFont = AppFont.MODERN,
)

/** Local interface preferences only: language, theme and font. No account, nothing uploaded. */
internal class SettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("fares_blur_settings", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(load())
    val state = mutable.asStateFlow()

    fun update(change: (UserSettings) -> UserSettings) {
        val next = change(mutable.value)
        if (next == mutable.value) return
        preferences.edit()
            .putString("language", next.language.key)
            .putString("appearance", next.appearance.key)
            .putString("font", next.font.key)
            .apply()
        mutable.value = next
    }

    private fun load() = UserSettings(
        language = AppLanguage.entries.firstOrNull { it.key == preferences.getString("language", null) }
            ?: AppLanguage.ARABIC,
        appearance = Appearance.entries.firstOrNull { it.key == preferences.getString("appearance", null) }
            ?: Appearance.DARK,
        font = AppFont.entries.firstOrNull { it.key == preferences.getString("font", null) } ?: AppFont.MODERN,
    )
}

internal fun Context.localized(language: AppLanguage, base: Configuration = resources.configuration): Context =
    createConfigurationContext(Configuration(base).apply { setLocale(language.locale) })
