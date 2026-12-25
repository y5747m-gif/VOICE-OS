package com.faresblur.features.social

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.faresblur.R
import com.faresblur.core.model.AppGroup
import com.faresblur.core.model.CaptureProbeResult
import com.faresblur.core.model.CaptureProbeVerdict
import com.faresblur.core.model.ProtectedApp
import com.faresblur.core.model.resolveSupportLevel
import com.faresblur.core.registry.ProtectedAppRegistry
import com.faresblur.features.AppViewModel
import com.faresblur.features.capabilityRes
import com.faresblur.features.components.FaresBackground
import com.faresblur.features.components.GhostButton
import com.faresblur.features.components.GlassCard
import com.faresblur.features.components.InfoBanner
import com.faresblur.features.components.SectionHeader
import com.faresblur.features.components.StatusPill
import com.faresblur.features.components.Tone
import com.faresblur.features.components.toneColor
import com.faresblur.features.limitationRes
import com.faresblur.features.supportLevelLabel
import com.faresblur.features.supportLevelTone
import com.faresblur.features.theme.AccentSecondary
import com.faresblur.features.theme.BorderSubtle
import com.faresblur.features.theme.SurfaceCard
import com.faresblur.features.theme.TextPrimary
import com.faresblur.features.theme.TextSecondary

@Composable
fun SocialProtectionScreen(viewModel: AppViewModel) {
    val installed by viewModel.installedPackages.collectAsState()
    val probes by viewModel.probes.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val captureActive by viewModel.screenCaptureActive.collectAsState()
    val context = LocalContext.current

    val detected = ProtectedAppRegistry.apps.count { app ->
        app.packageNames.any { it in installed }
    }

    FaresBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = stringResource(R.string.social_title),
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.social_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(12.dp))
            InfoBanner(
                text = stringResource(
                    R.string.social_installed_count,
                    detected,
                    ProtectedAppRegistry.apps.size,
                ),
                tone = Tone.ACCENT,
            )
            if (!captureActive) {
                Spacer(Modifier.height(10.dp))
                InfoBanner(text = stringResource(R.string.social_probe_failed))
            }

            AppGroup.entries.forEach { group ->
                val apps = ProtectedAppRegistry.inGroup(group)
                Spacer(Modifier.height(18.dp))
                SectionHeader(
                    title = stringResource(
                        when (group) {
                            AppGroup.SOCIAL -> R.string.social_group_social
                            AppGroup.MESSAGING -> R.string.social_group_messaging
                            AppGroup.VIDEO -> R.string.social_group_video
                            AppGroup.BROWSERS -> R.string.social_group_browsers
                        },
                    ),
                    trailing = apps.size.toString(),
                )
                apps.forEach { app ->
                    AppCard(
                        app = app,
                        label = appLabel(context, app.primaryPackage),
                        installed = app.packageNames.any { it in installed },
                        probe = probes[app.id],
                        enabled = app.id !in settings.disabledAppIds,
                        onToggle = { viewModel.setAppEnabled(app.id, it) },
                        onProbe = { viewModel.runProbe(app.id) },
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun AppCard(
    app: ProtectedApp,
    label: String,
    installed: Boolean,
    probe: CaptureProbeResult?,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onProbe: () -> Unit,
) {
    val level = resolveSupportLevel(app, probe)
    val tone = supportLevelTone(level)

    GlassCard(modifier = Modifier.padding(bottom = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(38.dp)
                    .height(38.dp)
                    .background(SurfaceCard, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label.take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = AccentSecondary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = stringResource(
                        if (installed) R.string.social_installed else R.string.social_not_installed,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
            }
            StatusPill(text = supportLevelLabel(level), tone = tone)
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.social_capabilities) + ":",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
        }
        Spacer(Modifier.height(5.dp))
        Column {
            app.capabilities.forEach { capability ->
                Text(
                    text = "• " + stringResource(capabilityRes(capability)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AccentSecondary,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.social_limitations) + ":",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
        )
        Spacer(Modifier.height(4.dp))
        app.limitations.forEach { limitation ->
            Text(
                text = "• " + stringResource(limitationRes(limitation)),
                style = MaterialTheme.typography.bodyMedium,
                color = toneColor(if (installed) Tone.WARNING else Tone.NEUTRAL),
            )
        }

        if (probe != null) {
            Spacer(Modifier.height(8.dp))
            val (messageRes, probeTone) = when (probe.verdict) {
                CaptureProbeVerdict.CAPTURABLE -> R.string.social_probe_capturable to Tone.POSITIVE
                CaptureProbeVerdict.BLOCKED -> R.string.social_probe_blocked to Tone.DANGER
                CaptureProbeVerdict.UNKNOWN -> R.string.social_probe_failed to Tone.NEUTRAL
            }
            Text(
                text = stringResource(messageRes),
                style = MaterialTheme.typography.bodyMedium,
                color = toneColor(probeTone),
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.weight(1f)) {
                GhostButton(
                    text = stringResource(R.string.social_app_toggle) + " " +
                        stringResource(if (enabled) R.string.common_on else R.string.common_off),
                    tone = if (enabled) Tone.ACCENT else Tone.NEUTRAL,
                    onClick = { onToggle(!enabled) },
                )
            }
            Box(Modifier.weight(1f)) {
                GhostButton(
                    text = stringResource(R.string.social_probe),
                    tone = Tone.NEUTRAL,
                    enabled = installed,
                    onClick = onProbe,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(BorderSubtle.copy(alpha = 0.4f)),
        )
    }
}

private fun appLabel(context: Context, packageName: String): String = runCatching {
    val info = context.packageManager.getApplicationInfo(packageName, 0)
    context.packageManager.getApplicationLabel(info).toString()
}.getOrDefault(packageName)
