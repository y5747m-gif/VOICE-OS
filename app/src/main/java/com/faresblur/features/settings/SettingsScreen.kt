package com.faresblur.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.faresblur.BuildConfig
import com.faresblur.R
import com.faresblur.core.config.ProtectionSettings
import com.faresblur.features.AppViewModel
import com.faresblur.features.components.FaresBackground
import com.faresblur.features.components.GhostButton
import com.faresblur.features.components.GlassCard
import com.faresblur.features.components.SectionHeader
import com.faresblur.features.components.SegmentedChoice
import com.faresblur.features.components.SettingSwitchRow
import com.faresblur.features.components.StatusPill
import com.faresblur.features.components.Tone
import com.faresblur.features.theme.AccentSecondary
import com.faresblur.features.theme.TextPrimary
import com.faresblur.features.theme.TextSecondary
import com.faresblur.monitoring.DeviceConditions

@Composable
fun SettingsScreen(
    viewModel: AppViewModel,
    onOpenPrivacy: () -> Unit,
    onOpenOnboarding: () -> Unit,
) {
    val settings by viewModel.settings.collectAsState()
    val permissions by viewModel.permissions.collectAsState()
    val diagnostics by viewModel.diagnostics.collectAsState()
    val diagnosticsRunning by viewModel.diagnosticsRunning.collectAsState()
    val context = LocalContext.current
    val tier = remember { DeviceConditions(context).deviceTier().name }

    FaresBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )

            Spacer(Modifier.height(18.dp))
            SectionHeader(title = stringResource(R.string.settings_language))
            GlassCard {
                SegmentedChoice(
                    options = listOf(
                        stringResource(R.string.settings_language_system),
                        stringResource(R.string.settings_language_en),
                        stringResource(R.string.settings_language_ar),
                    ),
                    selectedIndex = when (settings.languageTag) {
                        ProtectionSettings.LANGUAGE_SYSTEM -> 0
                        "en" -> 1
                        "ar" -> 2
                        else -> 0
                    },
                    onSelect = { index ->
                        viewModel.setLanguage(
                            when (index) {
                                1 -> "en"
                                2 -> "ar"
                                else -> ProtectionSettings.LANGUAGE_SYSTEM
                            },
                        )
                    },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.settings_theme_dark),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(title = stringResource(R.string.settings_notifications))
            GlassCard {
                SettingSwitchRow(
                    title = stringResource(R.string.settings_notify_events),
                    checked = settings.notifyOnEvents,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(notifyOnEvents = enabled) }
                    },
                )
                SettingSwitchRow(
                    title = stringResource(R.string.settings_notify_failures),
                    checked = settings.notifyOnFailure,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(notifyOnFailure = enabled) }
                    },
                )
                SettingSwitchRow(
                    title = stringResource(R.string.perm_notifications_title),
                    description = stringResource(R.string.perm_notifications_why),
                    checked = permissions.notificationsGranted,
                    enabled = false,
                    onCheckedChange = { viewModel.openNotificationSettings() },
                )
                if (!permissions.notificationsGranted) {
                    Spacer(Modifier.height(8.dp))
                    GhostButton(
                        text = stringResource(R.string.common_open_settings),
                        tone = Tone.ACCENT,
                        onClick = viewModel::openNotificationSettings,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(title = stringResource(R.string.settings_protection))
            GlassCard {
                SettingSwitchRow(
                    title = stringResource(R.string.dashboard_layer_image),
                    checked = settings.imageProtectionEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(imageProtectionEnabled = enabled) }
                    },
                )
                SettingSwitchRow(
                    title = stringResource(R.string.dashboard_layer_video),
                    checked = settings.videoProtectionEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(videoProtectionEnabled = enabled) }
                    },
                )
                SettingSwitchRow(
                    title = stringResource(R.string.dashboard_layer_web),
                    checked = settings.websiteFilteringEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(websiteFilteringEnabled = enabled) }
                        if (enabled) viewModel.toggleVpn(true) else viewModel.toggleVpn(false)
                    },
                )
                SettingSwitchRow(
                    title = stringResource(R.string.dashboard_layer_search),
                    checked = settings.searchProtectionEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(searchProtectionEnabled = enabled) }
                    },
                )
                SettingSwitchRow(
                    title = stringResource(R.string.web_safesearch),
                    checked = settings.safeSearchEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(safeSearchEnabled = enabled) }
                    },
                )
                SettingSwitchRow(
                    title = stringResource(R.string.settings_battery_opt),
                    description = stringResource(
                        if (permissions.batteryOptimisationIgnored) {
                            R.string.settings_battery_opt_on
                        } else {
                            R.string.settings_battery_opt_off
                        },
                    ),
                    checked = permissions.batteryOptimisationIgnored,
                    enabled = false,
                    onCheckedChange = { viewModel.requestBatteryExemption() },
                )
                if (!permissions.batteryOptimisationIgnored) {
                    Spacer(Modifier.height(8.dp))
                    GhostButton(
                        text = stringResource(R.string.perm_battery_title),
                        tone = Tone.ACCENT,
                        onClick = viewModel::requestBatteryExemption,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(title = stringResource(R.string.settings_diagnostics))
            GlassCard {
                Text(
                    text = stringResource(R.string.settings_diagnostics_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                GhostButton(
                    text = stringResource(
                        if (diagnosticsRunning) R.string.common_loading else R.string.settings_run_diagnostics,
                    ),
                    tone = Tone.ACCENT,
                    enabled = !diagnosticsRunning,
                    onClick = viewModel::runDiagnostics,
                )
                if (diagnostics.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    diagnostics.forEach { result ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(result.titleRes),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = result.detail,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                            }
                            StatusPill(
                                text = stringResource(R.string.common_ok),
                                tone = if (result.passed) Tone.POSITIVE else Tone.WARNING,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(title = stringResource(R.string.settings_about))
            GlassCard {
                Text(
                    text = stringResource(
                        R.string.settings_version,
                        BuildConfig.VERSION_NAME,
                        BuildConfig.VERSION_CODE,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_device_tier, tier),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AccentSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.settings_disclaimer),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.settings_policy_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(14.dp))
                GhostButton(
                    text = stringResource(R.string.privacy_title),
                    tone = Tone.ACCENT,
                    onClick = onOpenPrivacy,
                )
                Spacer(Modifier.height(8.dp))
                GhostButton(
                    text = stringResource(R.string.settings_reset_onboarding),
                    tone = Tone.NEUTRAL,
                    onClick = {
                        viewModel.resetOnboarding()
                        onOpenOnboarding()
                    },
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}
