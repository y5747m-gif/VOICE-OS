package com.faresblur.features.permissions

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.faresblur.R
import com.faresblur.features.AppViewModel
import com.faresblur.features.components.FaresBackground
import com.faresblur.features.components.GhostButton
import com.faresblur.features.components.GlassCard
import com.faresblur.features.components.PrimaryButton
import com.faresblur.features.components.StatusPill
import com.faresblur.features.components.Tone
import com.faresblur.features.theme.AccentSecondary
import com.faresblur.features.theme.TextPrimary
import com.faresblur.features.theme.TextSecondary

/**
 * Permission wizard. Every step shows the real system state and the exact reason the
 * permission is needed; nothing is requested automatically in the background.
 */
@Composable
fun PermissionWizardScreen(
    viewModel: AppViewModel,
    onRequestNotifications: () -> Unit,
    onDone: () -> Unit,
) {
    val permissions by viewModel.permissions.collectAsState()
    val captureActive by viewModel.screenCaptureActive.collectAsState()
    val vpnActive by viewModel.vpnActive.collectAsState()

    FaresBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.perm_wizard_title),
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.perm_wizard_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(20.dp))

            PermissionCard(
                title = stringResource(R.string.perm_accessibility_title),
                why = stringResource(R.string.perm_accessibility_why),
                granted = permissions.accessibilityEnabled,
                actionLabel = stringResource(R.string.common_open_settings),
                onAction = viewModel::openAccessibilitySettings,
            )

            PermissionCard(
                title = stringResource(R.string.perm_projection_title),
                why = stringResource(R.string.perm_projection_why),
                granted = captureActive,
                actionLabel = stringResource(
                    if (captureActive) R.string.common_enabled else R.string.common_enable,
                ),
                enabled = !captureActive,
                onAction = viewModel::requestCapturePermission,
            )

            PermissionCard(
                title = stringResource(R.string.perm_vpn_title),
                why = stringResource(R.string.perm_vpn_why),
                granted = permissions.vpnConsentGranted && vpnActive,
                actionLabel = stringResource(R.string.common_enable),
                onAction = { viewModel.toggleVpn(true) },
            )

            PermissionCard(
                title = stringResource(R.string.perm_notifications_title),
                why = stringResource(R.string.perm_notifications_why),
                granted = permissions.notificationsGranted,
                actionLabel = stringResource(R.string.common_enable),
                onAction = onRequestNotifications,
            )

            PermissionCard(
                title = stringResource(R.string.perm_battery_title),
                why = stringResource(R.string.perm_battery_why),
                granted = permissions.batteryOptimisationIgnored,
                actionLabel = stringResource(R.string.common_open_settings),
                onAction = viewModel::requestBatteryExemption,
            )

            Spacer(Modifier.height(18.dp))
            PrimaryButton(
                text = stringResource(R.string.perm_finish),
                onClick = onDone,
            )
            Spacer(Modifier.height(10.dp))
            GhostButton(
                text = stringResource(R.string.common_skip),
                tone = Tone.NEUTRAL,
                onClick = onDone,
            )
            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.settings_disclaimer),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun PermissionCard(
    title: String,
    why: String,
    granted: Boolean,
    actionLabel: String,
    enabled: Boolean = true,
    onAction: () -> Unit,
) {
    GlassCard(modifier = Modifier.padding(bottom = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.padding(horizontal = 4.dp))
            StatusPill(
                text = stringResource(if (granted) R.string.common_granted else R.string.common_not_granted),
                tone = if (granted) Tone.POSITIVE else Tone.NEUTRAL,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = why,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        if (!granted) {
            Spacer(Modifier.height(12.dp))
            GhostButton(
                text = actionLabel,
                enabled = enabled,
                tone = Tone.ACCENT,
                onClick = onAction,
            )
        } else {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.dashboard_status_active),
                style = MaterialTheme.typography.labelSmall,
                color = AccentSecondary,
            )
        }
    }
}
