package com.faresblur.features.dashboard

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faresblur.R
import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.EngineKind
import com.faresblur.core.model.ProtectionModule
import com.faresblur.core.model.ServiceState
import com.faresblur.database.ProtectionEventEntity
import com.faresblur.features.AppViewModel
import com.faresblur.features.components.ConfidenceBar
import com.faresblur.features.components.FaresBackground
import com.faresblur.features.components.GhostButton
import com.faresblur.features.components.GlassCard
import com.faresblur.features.components.InfoBanner
import com.faresblur.features.components.MetricTile
import com.faresblur.features.components.PrimaryButton
import com.faresblur.features.components.SectionHeader
import com.faresblur.features.components.StatusPill
import com.faresblur.features.components.Tone
import com.faresblur.features.components.toneColor
import com.faresblur.features.contentCategoryLabel
import com.faresblur.features.contentCategoryTone
import com.faresblur.features.moduleLabel
import com.faresblur.features.relativeTime
import com.faresblur.features.serviceStateLabel
import com.faresblur.features.serviceStateTone
import com.faresblur.features.theme.AccentPrimary
import com.faresblur.features.theme.AccentSecondary
import com.faresblur.features.theme.BorderSubtle
import com.faresblur.features.theme.SurfaceCard
import com.faresblur.features.theme.TextPrimary
import com.faresblur.features.theme.TextSecondary

@Composable
fun DashboardScreen(
    viewModel: AppViewModel,
    onOpenAi: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPrivacy: () -> Unit,
) {
    val settings by viewModel.settings.collectAsState()
    val layers by viewModel.layers.collectAsState()
    val engineInfo by viewModel.engineInfo.collectAsState()
    val captureActive by viewModel.screenCaptureActive.collectAsState()
    val vpnActive by viewModel.vpnActive.collectAsState()
    val eventsToday by viewModel.eventsToday.collectAsState()
    val frames by viewModel.framesAnalysed.collectAsState()
    val lastInference by viewModel.lastInferenceMillis.collectAsState()
    val foreground by viewModel.foregroundPackage.collectAsState()
    val recent by viewModel.recentEvents.collectAsState()
    val summary by viewModel.summary.collectAsState()
    val throttle by viewModel.throttleReason.collectAsState()

    val operating = layers.values.count { it.state.isOperating }
    val totalLayers = ProtectionModule.entries.size
    val anyOperating = operating > 0
    val headlineTone = when {
        captureActive && vpnActive -> Tone.POSITIVE
        anyOperating -> Tone.WARNING
        else -> Tone.NEUTRAL
    }
    val headlineRes = when {
        captureActive && vpnActive -> R.string.dashboard_status_active
        anyOperating -> R.string.dashboard_status_partial
        else -> R.string.dashboard_status_inactive
    }

    FaresBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.4.sp),
                        color = AccentSecondary,
                    )
                    Text(
                        text = stringResource(R.string.dashboard_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                    )
                }
                StatusPill(text = stringResource(headlineRes), tone = headlineTone)
            }

            Spacer(Modifier.height(16.dp))

            GlassCard(accent = toneColor(headlineTone).copy(alpha = 0.5f)) {
                Text(
                    text = stringResource(headlineRes),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (anyOperating) {
                        stringResource(R.string.dashboard_status_body_active, operating, totalLayers)
                    } else {
                        stringResource(R.string.dashboard_status_body_inactive)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!captureActive) {
                        Box(Modifier.weight(1f)) {
                            PrimaryButton(
                                text = stringResource(R.string.dashboard_start),
                                onClick = viewModel::requestCapturePermission,
                            )
                        }
                    } else {
                        Box(Modifier.weight(1f)) {
                            GhostButton(
                                text = stringResource(R.string.dashboard_stop),
                                tone = Tone.DANGER,
                                onClick = viewModel::stopProtection,
                            )
                        }
                    }
                    if (!vpnActive) {
                        Box(Modifier.weight(1f)) {
                            GhostButton(
                                text = stringResource(R.string.web_adult_blocking),
                                tone = Tone.ACCENT,
                                onClick = { viewModel.toggleVpn(true) },
                            )
                        }
                    } else {
                        Box(Modifier.weight(1f)) {
                            GhostButton(
                                text = stringResource(R.string.common_disable) + " DNS",
                                tone = Tone.NEUTRAL,
                                onClick = { viewModel.toggleVpn(false) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.dashboard_foreground_app) + ": " +
                        (foreground ?: stringResource(R.string.dashboard_foreground_none)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!settings.protectionEnabled) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.dashboard_status_body_inactive),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile(
                    value = eventsToday.toString(),
                    label = stringResource(R.string.dashboard_events_today),
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    value = summary.total.toString(),
                    label = stringResource(R.string.dashboard_blocked_total),
                    modifier = Modifier.weight(1f),
                    accent = AccentSecondary,
                )
                MetricTile(
                    value = if (lastInference > 0) "$lastInference" else "—",
                    label = stringResource(R.string.dashboard_engine_latency, lastInference.toInt()),
                    modifier = Modifier.weight(1f),
                    accent = Tone.NEUTRAL.let { TextSecondary },
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.dashboard_frames, frames),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            if (throttle != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.dashboard_throttled, throttle ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = toneColor(Tone.WARNING),
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(
                title = stringResource(R.string.dashboard_layers),
                trailing = "$operating/$totalLayers",
            )
            GlassCard {
                ProtectionModule.entries.forEachIndexed { index, module ->
                    val health = layers[module]
                    val state = health?.state ?: ServiceState.STOPPED
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .background(toneColor(serviceStateTone(state)), RoundedCornerShape(999.dp)),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = moduleLabel(module),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        StatusPill(text = serviceStateLabel(state), tone = serviceStateTone(state))
                    }
                    if (index != ProtectionModule.entries.lastIndex) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(BorderSubtle.copy(alpha = 0.45f)),
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(title = stringResource(R.string.dashboard_engine))
            GlassCard(
                accent = if (engineInfo?.kind == EngineKind.HEURISTIC_BASELINE) {
                    toneColor(Tone.WARNING).copy(alpha = 0.5f)
                } else {
                    BorderSubtle
                },
            ) {
                Text(
                    text = when (engineInfo?.kind) {
                        EngineKind.TFLITE_MODEL -> stringResource(R.string.dashboard_engine_tflite)
                        EngineKind.HEURISTIC_BASELINE -> stringResource(R.string.dashboard_engine_heuristic)
                        null -> stringResource(R.string.common_loading)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                if (engineInfo != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${engineInfo!!.name} · input ${engineInfo!!.inputSize}px",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
                if (engineInfo?.kind == EngineKind.HEURISTIC_BASELINE) {
                    Spacer(Modifier.height(10.dp))
                    InfoBanner(text = stringResource(R.string.dashboard_engine_heuristic_note))
                }
                Spacer(Modifier.height(12.dp))
                GhostButton(
                    text = stringResource(R.string.nav_ai),
                    tone = Tone.ACCENT,
                    onClick = onOpenAi,
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(
                title = stringResource(R.string.dashboard_recent_events),
                trailing = summary.total.toString(),
            )
            GlassCard {
                if (recent.isEmpty()) {
                    Text(
                        text = stringResource(R.string.dashboard_no_events),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                } else {
                    recent.take(5).forEach { event -> EventRow(event) }
                }
                Spacer(Modifier.height(10.dp))
                GhostButton(
                    text = stringResource(R.string.dashboard_view_history),
                    tone = Tone.NEUTRAL,
                    onClick = onOpenHistory,
                )
            }

            Spacer(Modifier.height(14.dp))
            GhostButton(
                text = stringResource(R.string.privacy_title),
                tone = Tone.ACCENT,
                onClick = onOpenPrivacy,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.history_privacy_note),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun EventRow(event: ProtectionEventEntity) {
    val category = ContentCategory.fromOrdinal(event.category)
    val module = ProtectionModule.entries.firstOrNull { it.name == event.module }
    val tone = contentCategoryTone(category)

    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = module?.let { moduleLabel(it) } ?: event.module,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            StatusPill(text = contentCategoryLabel(category), tone = tone)
        }
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = relativeTime(event.timestamp),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Text(
                text = stringResource(R.string.history_confidence, event.confidencePercent),
                style = MaterialTheme.typography.labelSmall,
                color = toneColor(tone),
            )
        }
        Spacer(Modifier.height(6.dp))
        ConfidenceBar(percent = event.confidencePercent, tone = tone)
    }
}
