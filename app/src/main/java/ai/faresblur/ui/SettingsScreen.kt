package ai.faresblur.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ai.faresblur.BuildConfig
import ai.faresblur.R
import ai.faresblur.settings.AppFont
import ai.faresblur.settings.AppLanguage
import ai.faresblur.settings.Appearance
import ai.faresblur.settings.UserSettings

@Composable
internal fun SettingsScreen(
    config: UserSettings,
    update: ((UserSettings) -> UserSettings) -> Unit,
    navigate: (Page) -> Unit,
) {
    ScrollPage {
        PageHeading(
            stringResource(R.string.settings_kicker),
            stringResource(R.string.nav_settings),
            stringResource(R.string.settings_intro),
        )

        Panel {
            SectionTitle(stringResource(R.string.settings_language))
            Column(Modifier.selectableGroup()) {
                LanguageChoice(
                    stringResource(R.string.settings_language_arabic),
                    config.language == AppLanguage.ARABIC,
                ) { update { it.copy(language = AppLanguage.ARABIC) } }
                LanguageChoice(
                    stringResource(R.string.settings_language_english),
                    config.language == AppLanguage.ENGLISH,
                ) { update { it.copy(language = AppLanguage.ENGLISH) } }
            }
        }

        Panel {
            SectionTitle(stringResource(R.string.settings_appearance))
            Column(Modifier.selectableGroup()) {
                AppearanceChoice(
                    stringResource(R.string.settings_appearance_dark),
                    config.appearance == Appearance.DARK,
                ) { update { it.copy(appearance = Appearance.DARK) } }
                AppearanceChoice(
                    stringResource(R.string.settings_appearance_light),
                    config.appearance == Appearance.LIGHT,
                ) { update { it.copy(appearance = Appearance.LIGHT) } }
                AppearanceChoice(
                    stringResource(R.string.settings_appearance_system),
                    config.appearance == Appearance.SYSTEM,
                ) { update { it.copy(appearance = Appearance.SYSTEM) } }
            }
        }

        Panel {
            SectionTitle(stringResource(R.string.settings_font), stringResource(R.string.settings_font_detail))
            Column(Modifier.selectableGroup()) {
                AppFont.entries.forEach { font ->
                    SettingChoice(
                        title = fontLabel(font),
                        selected = config.font == font,
                    ) { update { it.copy(font = font) } }
                }
            }
        }

        Panel {
            SectionTitle(stringResource(R.string.settings_about_title), stringResource(R.string.settings_about_detail))
            Text(
                stringResource(R.string.app_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
            )
            HorizontalDivider(color = LocalBlurColors.current.line)
            Button(onClick = { navigate(Page.ABOUT) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.nav_about))
            }
        }
    }
}

@Composable
internal fun AboutScreen() {
    ScrollPage {
        PageHeading(
            stringResource(R.string.about_kicker),
            stringResource(R.string.app_name),
            stringResource(R.string.about_detail),
        )
        Panel {
            SectionTitle(stringResource(R.string.about_what_title))
            Text(stringResource(R.string.about_what), style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider(color = LocalBlurColors.current.line)
            SectionTitle(stringResource(R.string.about_privacy_title))
            Text(stringResource(R.string.about_privacy), style = MaterialTheme.typography.bodyMedium)
        }
        Panel {
            SectionTitle(stringResource(R.string.shield_limits_title))
            Notice(Glyph.INFO, stringResource(R.string.shield_limits))
            Notice(Glyph.ALERT, stringResource(R.string.about_no_guarantee), emphasized = true)
        }
        Panel {
            Text(
                stringResource(R.string.app_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun fontLabel(font: AppFont): String = stringResource(
    when (font) {
        AppFont.MODERN -> R.string.settings_font_modern
        AppFont.BOLD -> R.string.settings_font_bold
        AppFont.LIGHT -> R.string.settings_font_light
        AppFont.CONDENSED -> R.string.settings_font_condensed
        AppFont.SERIF -> R.string.settings_font_serif
        AppFont.MONO -> R.string.settings_font_mono
    },
)

@Composable
private fun LanguageChoice(label: String, selected: Boolean, onClick: () -> Unit) =
    SettingChoice(label, selected, onClick)

@Composable
private fun AppearanceChoice(label: String, selected: Boolean, onClick: () -> Unit) =
    SettingChoice(label, selected, onClick)

@Composable
private fun SettingChoice(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RadioButton(selected, onClick = null)
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}
