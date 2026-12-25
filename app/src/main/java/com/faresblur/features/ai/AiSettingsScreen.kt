package com.faresblur.features.ai

import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.faresblur.R
import com.faresblur.core.config.BlurIntensity
import com.faresblur.core.config.Sensitivity
import com.faresblur.core.config.UncertainBehavior
import com.faresblur.core.model.EngineKind
import com.faresblur.features.AppViewModel
import com.faresblur.features.components.FaresBackground
import com.faresblur.features.components.GhostButton
import com.faresblur.features.components.GlassCard
import com.faresblur.features.components.InfoBanner
import com.faresblur.features.components.SectionHeader
import com.faresblur.features.components.SegmentedChoice
import com.faresblur.features.components.SettingSwitchRow
import com.faresblur.features.components.SliderRow
import com.faresblur.features.components.Tone
import com.faresblur.features.theme.AccentSecondary
import com.faresblur.features.theme.TextPrimary
import com.faresblur.features.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun AiSettingsScreen(viewModel: AppViewModel) {
    val settings by viewModel.settings.collectAsState()
    val engineInfo by viewModel.engineInfo.collectAsState()
    val selfTest by viewModel.selfTestResult.collectAsState()

    FaresBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = stringResource(R.string.ai_title),
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.ai_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )

            Spacer(Modifier.height(16.dp))
            SectionHeader(title = stringResource(R.string.ai_model_section))
            GlassCard {
                Text(
                    text = engineInfo?.name ?: stringResource(R.string.common_loading),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.ai_model_input) + ": " +
                        "${engineInfo?.inputSize ?: 0}px",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                if (engineInfo != null && engineInfo?.reason != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.ai_engine_reason, engineInfo!!.reason ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
                if (engineInfo?.kind == EngineKind.HEURISTIC_BASELINE) {
                    Spacer(Modifier.height(10.dp))
                    InfoBanner(text = stringResource(R.string.ai_engine_scale_note))
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.ai_calibration_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                GhostButton(
                    text = stringResource(R.string.ai_calibration_run),
                    tone = Tone.ACCENT,
                    onClick = viewModel::runSelfTest,
                )
                selfTest?.let { (passed, millis) ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            R.string.ai_calibration_result,
                            stringResource(
                                if (passed) R.string.ai_calibration_pass else R.string.ai_calibration_fail,
                            ),
                            millis.toInt(),
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (passed) AccentSecondary else com.faresblur.features.theme.ToneDanger,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(title = stringResource(R.string.ai_sensitivity))
            GlassCard {
                SegmentedChoice(
                    options = listOf(
                        stringResource(R.string.sensitivity_low),
                        stringResource(R.string.sensitivity_balanced),
                        stringResource(R.string.sensitivity_high),
                    ),
                    selectedIndex = when (settings.sensitivity) {
                        Sensitivity.LOW -> 0
                        Sensitivity.BALANCED -> 1
                        Sensitivity.HIGH -> 2
                    },
                    onSelect = { index ->
                        viewModel.setSensitivity(
                            when (index) {
                                0 -> Sensitivity.LOW
                                2 -> Sensitivity.HIGH
                                else -> Sensitivity.BALANCED
                            },
                        )
                    },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.ai_sensitivity_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(
                        R.string.ai_threshold_current,
                        (settings.suggestiveThreshold * 100).roundToInt(),
                        (settings.explicitThreshold * 100).roundToInt(),
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = AccentSecondary,
                )
                SliderRow(
                    title = stringResource(R.string.ai_threshold_suggestive),
                    valueLabel = stringResource(
                        R.string.ai_threshold_hint,
                        (settings.suggestiveThreshold * 100).roundToInt(),
                    ),
                    value = settings.suggestiveThreshold,
                    valueRange = 0.30f..0.95f,
                    onValueChange = viewModel::setSuggestiveThreshold,
                )
                SliderRow(
                    title = stringResource(R.string.ai_threshold_explicit),
                    valueLabel = stringResource(
                        R.string.ai_threshold_hint,
                        (settings.explicitThreshold * 100).roundToInt(),
                    ),
                    value = settings.explicitThreshold,
                    valueRange = 0.35f..0.99f,
                    onValueChange = viewModel::setExplicitThreshold,
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(title = stringResource(R.string.ai_blur_intensity))
            GlassCard {
                SegmentedChoice(
                    options = listOf(
                        stringResource(R.string.ai_blur_intensity_low),
                        stringResource(R.string.ai_blur_intensity_medium),
                        stringResource(R.string.ai_blur_intensity_high),
                    ),
                    selectedIndex = when (settings.blurIntensity) {
                        BlurIntensity.LIGHT -> 0
                        BlurIntensity.MEDIUM -> 1
                        BlurIntensity.STRONG -> 2
                    },
                    onSelect = { index ->
                        viewModel.setBlurIntensity(
                            when (index) {
                                0 -> BlurIntensity.LIGHT
                                2 -> BlurIntensity.STRONG
                                else -> BlurIntensity.MEDIUM
                            },
                        )
                    },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.ai_blur_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(title = stringResource(R.string.ai_uncertain_behavior))
            GlassCard {
                SegmentedChoice(
                    options = listOf(
                        stringResource(R.string.ai_uncertain_blur),
                        stringResource(R.string.ai_uncertain_allow),
                        stringResource(R.string.ai_uncertain_block),
                    ),
                    selectedIndex = when (settings.uncertainBehavior) {
                        UncertainBehavior.PROTECTIVE_BLUR -> 0
                        UncertainBehavior.ALLOW -> 1
                        UncertainBehavior.BLOCK -> 2
                    },
                    onSelect = { index ->
                        viewModel.setUncertainBehavior(
                            when (index) {
                                0 -> UncertainBehavior.PROTECTIVE_BLUR
                                2 -> UncertainBehavior.BLOCK
                                else -> UncertainBehavior.ALLOW
                            },
                        )
                    },
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(title = stringResource(R.string.ai_image_section))
            GlassCard {
                SettingSwitchRow(
                    title = stringResource(R.string.dashboard_layer_image),
                    description = stringResource(R.string.ai_image_section),
                    checked = settings.imageProtectionEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(imageProtectionEnabled = enabled) }
                    },
                )
                SettingSwitchRow(
                    title = stringResource(R.string.dashboard_layer_video),
                    description = stringResource(R.string.ai_video_section),
                    checked = settings.videoProtectionEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(videoProtectionEnabled = enabled) }
                    },
                )
                SliderRow(
                    title = stringResource(R.string.ai_frame_interval),
                    valueLabel = stringResource(
                        R.string.ai_frame_interval_hint,
                        settings.frameIntervalMillis,
                    ),
                    value = settings.frameIntervalMillis.toFloat(),
                    valueRange = 150f..2_000f,
                    steps = 36,
                    onValueChange = { viewModel.setFrameInterval(it.roundToInt()) },
                )
                SettingSwitchRow(
                    title = stringResource(R.string.ai_battery_guard),
                    checked = settings.batteryAwareThrottling,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(batteryAwareThrottling = enabled) }
                    },
                )
                SettingSwitchRow(
                    title = stringResource(R.string.ai_thermal_guard),
                    checked = settings.thermalThrottling,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(thermalThrottling = enabled) }
                    },
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}
