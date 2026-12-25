package com.faresblur.features.history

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.faresblur.R
import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.ProtectionModule
import com.faresblur.database.ProtectionEventEntity
import com.faresblur.features.AppViewModel
import com.faresblur.features.components.ConfidenceBar
import com.faresblur.features.components.EmptyState
import com.faresblur.features.components.FaresBackground
import com.faresblur.features.components.GhostButton
import com.faresblur.features.components.GlassCard
import com.faresblur.features.components.InfoBanner
import com.faresblur.features.components.MetricTile
import com.faresblur.features.components.SectionHeader
import com.faresblur.features.components.SliderRow
import com.faresblur.features.components.StatusPill
import com.faresblur.features.components.Tone
import com.faresblur.features.components.toneColor
import com.faresblur.features.contentCategoryLabel
import com.faresblur.features.contentCategoryTone
import com.faresblur.features.moduleLabel
import com.faresblur.features.relativeTime
import com.faresblur.features.theme.BorderSubtle
import com.faresblur.features.theme.TextPrimary
import com.faresblur.features.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun HistoryScreen(viewModel: AppViewModel) {
    val summary by viewModel.summary.collectAsState()
    val recent by viewModel.recentEvents.collectAsState()
    val settings by viewModel.settings.collectAsState()

    FaresBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = stringResource(R.string.history_title),
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.history_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile(
                    value = summary.total.toString(),
                    label = stringResource(R.string.history_total),
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    value = summary.web.toString(),
                    label = stringResource(R.string.history_web),
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    value = summary.search.toString(),
                    label = stringResource(R.string.history_search),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile(
                    value = summary.images.toString(),
                    label = stringResource(R.string.history_images),
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    value = summary.videos.toString(),
                    label = stringResource(R.string.history_videos),
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    value = viewModel.eventsToday.collectAsState().value.toString(),
                    label = stringResource(R.string.dashboard_events_today),
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(title = stringResource(R.string.history_recent))
            GlassCard {
                if (recent.isEmpty()) {
                    EmptyState(text = stringResource(R.string.history_empty))
                } else {
                    recent.forEachIndexed { index, event ->
                        EventRow(event)
                        if (index != recent.lastIndex) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(BorderSubtle.copy(alpha = 0.4f)),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionHeader(title = stringResource(R.string.history_retention))
            GlassCard {
                SliderRow(
                    title = stringResource(R.string.history_retention),
                    valueLabel = stringResource(
                        R.string.history_retention_value,
                        settings.historyRetentionDays,
                    ),
                    value = settings.historyRetentionDays.toFloat(),
                    valueRange = 1f..180f,
                    steps = 179,
                    onValueChange = { viewModel.setRetentionDays(it.roundToInt()) },
                )
                Spacer(Modifier.height(8.dp))
                InfoBanner(text = stringResource(R.string.history_privacy_note), tone = Tone.ACCENT)
                Spacer(Modifier.height(12.dp))
                GhostButton(
                    text = stringResource(R.string.history_clear),
                    tone = Tone.DANGER,
                    onClick = viewModel::clearHistory,
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
internal fun EventRow(event: ProtectionEventEntity) {
    val category = ContentCategory.fromOrdinal(event.category)
    val module = ProtectionModule.entries.firstOrNull { it.name == event.module }
    val tone = contentCategoryTone(category)

    Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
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
        Spacer(Modifier.height(4.dp))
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
                text = stringResource(R.string.history_confidence, event.confidencePercent) +
                    (event.subject?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = toneColor(tone),
            )
        }
        Spacer(Modifier.height(6.dp))
        ConfidenceBar(percent = event.confidencePercent, tone = tone)
    }
}
