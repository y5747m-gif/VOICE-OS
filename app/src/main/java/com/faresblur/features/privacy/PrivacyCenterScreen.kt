package com.faresblur.features.privacy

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.faresblur.R
import com.faresblur.features.AppViewModel
import com.faresblur.features.components.FaresBackground
import com.faresblur.features.components.GhostButton
import com.faresblur.features.components.GlassCard
import com.faresblur.features.components.SectionHeader
import com.faresblur.features.components.StatusPill
import com.faresblur.features.components.Tone
import com.faresblur.features.theme.AccentSecondary
import com.faresblur.features.theme.TextPrimary
import com.faresblur.features.theme.TextSecondary

@Composable
fun PrivacyCenterScreen(viewModel: AppViewModel) {
    val permissions by viewModel.permissions.collectAsState()
    val engineInfo by viewModel.engineInfo.collectAsState()
    val probes by viewModel.probes.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }

    FaresBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = stringResource(R.string.privacy_title),
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.privacy_no_sale),
                style = MaterialTheme.typography.bodyMedium,
                color = AccentSecondary,
            )

            Spacer(Modifier.height(16.dp))
            SectionHeader(title = stringResource(R.string.privacy_local))
            GlassCard {
                PrivacyLine(
                    title = stringResource(R.string.privacy_local),
                    body = stringResource(R.string.privacy_local_body),
                )
                PrivacyLine(
                    title = stringResource(R.string.privacy_no_upload),
                    body = stringResource(R.string.privacy_no_upload_body),
                )
                PrivacyLine(
                    title = stringResource(R.string.privacy_no_storage),
                    body = stringResource(R.string.privacy_no_storage_body),
                )
                PrivacyLine(
                    title = stringResource(R.string.privacy_keystore),
                    body = stringResource(R.string.privacy_keystore_value),
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(title = stringResource(R.string.privacy_permissions))
            GlassCard {
                PermissionLine(
                    stringResource(R.string.perm_accessibility_title),
                    permissions.accessibilityEnabled,
                )
                PermissionLine(
                    stringResource(R.string.perm_vpn_title),
                    permissions.vpnConsentGranted,
                )
                PermissionLine(
                    stringResource(R.string.perm_notifications_title),
                    permissions.notificationsGranted,
                )
                PermissionLine(
                    stringResource(R.string.perm_projection_title),
                    viewModel.screenCaptureActive.collectAsState().value,
                )
                PermissionLine(
                    stringResource(R.string.perm_battery_title),
                    permissions.batteryOptimisationIgnored,
                    optional = true,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = engineInfo?.let {
                        stringResource(R.string.ai_engine_reason, "${it.kind} (${it.reason ?: "ok"})")
                    } ?: stringResource(R.string.common_loading),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(title = stringResource(R.string.privacy_data))
            GlassCard {
                Text(
                    text = stringResource(R.string.privacy_data_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.privacy_probes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                    )
                    StatusPill(text = probes.size.toString(), tone = Tone.ACCENT)
                }
                Spacer(Modifier.height(14.dp))
                GhostButton(
                    text = stringResource(R.string.privacy_delete),
                    tone = Tone.DANGER,
                    onClick = { confirmDelete = true },
                )
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.settings_disclaimer),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.privacy_policy) + " · docs/PRIVACY_POLICY.md",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Spacer(Modifier.height(28.dp))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.privacy_delete)) },
            text = { Text(stringResource(R.string.privacy_delete_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteAllLocalData()
                        confirmDelete = false
                    },
                ) {
                    Text(stringResource(R.string.common_delete), color = com.faresblur.features.theme.ToneDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
            containerColor = com.faresblur.features.theme.SurfaceCard,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
        )
    }
}

@Composable
private fun PrivacyLine(title: String, body: String) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Spacer(Modifier.height(3.dp))
        Text(text = body, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    }
}

@Composable
private fun PermissionLine(title: String, granted: Boolean, optional: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f),
        )
        StatusPill(
            text = stringResource(
                when {
                    granted -> R.string.common_granted
                    optional -> R.string.common_not_granted
                    else -> R.string.common_not_granted
                },
            ),
            tone = if (granted) Tone.POSITIVE else Tone.NEUTRAL,
        )
    }
}
