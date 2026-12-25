package com.faresblur.features.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faresblur.features.theme.AccentPrimary
import com.faresblur.features.theme.AccentSecondary
import com.faresblur.features.theme.BgPrimary
import com.faresblur.features.theme.BgSecondary
import com.faresblur.features.theme.BorderSubtle
import com.faresblur.features.theme.SurfaceCard
import com.faresblur.features.theme.TextPrimary
import com.faresblur.features.theme.TextSecondary
import com.faresblur.features.theme.ToneDanger
import com.faresblur.features.theme.TonePositive
import com.faresblur.features.theme.ToneWarning
import kotlin.math.min

enum class Tone { POSITIVE, WARNING, DANGER, NEUTRAL, ACCENT }

fun toneColor(tone: Tone): Color = when (tone) {
    Tone.POSITIVE -> TonePositive
    Tone.WARNING -> ToneWarning
    Tone.DANGER -> ToneDanger
    Tone.NEUTRAL -> TextSecondary
    Tone.ACCENT -> AccentSecondary
}

/** AMOLED background with a subtle cyber grid and two electric-blue glows. */
@Composable
fun FaresBackground(content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(BgPrimary, BgSecondary, BgPrimary),
                ),
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val step = 56.dp.toPx()
            val lineColor = Color(0x0AFFFFFF)
            var x = 0f
            while (x < size.width) {
                drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(lineColor, Offset(0f, y), Offset(size.width, y), 1f)
                y += step
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x220878FF), Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.08f),
                    radius = size.minDimension * 0.75f,
                ),
                radius = size.minDimension * 0.75f,
                center = Offset(size.width * 0.85f, size.height * 0.08f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x1419E0FF), Color.Transparent),
                    center = Offset(size.width * 0.05f, size.height * 0.85f),
                    radius = size.minDimension * 0.6f,
                ),
                radius = size.minDimension * 0.6f,
                center = Offset(size.width * 0.05f, size.height * 0.85f),
            )
        }
        Column(modifier = Modifier.fillMaxSize(), content = content)
    }
}

/** Geometric shield mark. No cartoon shapes, no emoji. */
@Composable
fun FaresLogo(
    modifier: Modifier = Modifier,
    animated: Boolean = false,
    tint: Color = AccentSecondary,
) {
    val pulse = if (animated) {
        val transition = rememberInfiniteTransition(label = "logo-pulse")
        val value by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "logo-glow",
        )
        value
    } else {
        1f
    }

    Canvas(modifier = modifier) {
        val s = min(size.width, size.height)
        val cx = size.width / 2f
        val cy = size.height / 2f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(AccentPrimary.copy(alpha = 0.30f * pulse), Color.Transparent),
                center = Offset(cx, cy),
                radius = s * 0.55f,
            ),
            radius = s * 0.55f,
            center = Offset(cx, cy),
        )

        val shield = Path().apply {
            moveTo(cx, cy - s * 0.40f)
            lineTo(cx + s * 0.30f, cy - s * 0.26f)
            lineTo(cx + s * 0.30f, cy + s * 0.06f)
            cubicTo(
                cx + s * 0.30f, cy + s * 0.26f,
                cx + s * 0.13f, cy + s * 0.38f,
                cx, cy + s * 0.44f,
            )
            cubicTo(
                cx - s * 0.13f, cy + s * 0.38f,
                cx - s * 0.30f, cy + s * 0.26f,
                cx - s * 0.30f, cy + s * 0.06f,
            )
            lineTo(cx - s * 0.30f, cy - s * 0.26f)
            close()
        }
        drawPath(shield, color = tint.copy(alpha = 0.92f), style = Stroke(width = s * 0.028f))
        drawCircle(color = AccentPrimary, radius = s * 0.072f, center = Offset(cx, cy - s * 0.02f))
        drawLine(
            color = tint.copy(alpha = 0.55f),
            start = Offset(cx - s * 0.17f, cy + s * 0.60f),
            end = Offset(cx + s * 0.17f, cy + s * 0.60f),
            strokeWidth = s * 0.018f,
        )
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    accent: Color = BorderSubtle,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(SurfaceCard.copy(alpha = 0.86f), RoundedCornerShape(20.dp))
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .padding(18.dp),
        content = content,
    )
}

@Composable
fun SectionHeader(title: String, trailing: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
            color = TextSecondary,
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = AccentSecondary,
            )
        }
    }
}

@Composable
fun StatusPill(text: String, tone: Tone, modifier: Modifier = Modifier) {
    val color = toneColor(tone)
    Row(
        modifier = modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
            .border(1.dp, color.copy(alpha = 0.42f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(color, RoundedCornerShape(999.dp)),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.4.sp),
            color = color,
        )
    }
}

@Composable
fun MetricTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    accent: Color = AccentSecondary,
) {
    Column(
        modifier = modifier
            .background(SurfaceCard.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
            .border(1.dp, BorderSubtle.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.6.sp),
            color = accent,
        )
    }
}

@Composable
fun SettingSwitchRow(
    title: String,
    description: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) TextPrimary else TextSecondary,
            )
            if (description != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = BgPrimary,
                checkedTrackColor = AccentPrimary,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = SurfaceCard,
                uncheckedBorderColor = BorderSubtle,
            ),
        )
    }
}

@Composable
fun SliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit,
) {
    var local by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(valueLabel, style = MaterialTheme.typography.labelLarge, color = AccentSecondary)
        }
        androidx.compose.material3.Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onValueChange(local) },
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
}

/** Chips-based single choice, scrolls horizontally so long Arabic labels never clip. */
@Composable
fun SegmentedChoice(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .background(
                        if (selected) AccentPrimary.copy(alpha = 0.18f) else SurfaceCard,
                        RoundedCornerShape(12.dp),
                    )
                    .border(
                        1.dp,
                        if (selected) AccentPrimary.copy(alpha = 0.75f) else BorderSubtle,
                        RoundedCornerShape(12.dp),
                    )
                    .clickable { onSelect(index) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) TextPrimary else TextSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                if (enabled) {
                    Brush.horizontalGradient(listOf(AccentPrimary, AccentSecondary))
                } else {
                    Brush.horizontalGradient(listOf(BorderSubtle, BorderSubtle))
                },
                RoundedCornerShape(16.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (enabled) Color.White else TextSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun GhostButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: Tone = Tone.NEUTRAL,
    onClick: () -> Unit,
) {
    val color = toneColor(tone)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, color.copy(alpha = if (enabled) 0.55f else 0.2f), RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = if (enabled) color else TextSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun InfoBanner(text: String, tone: Tone = Tone.WARNING, modifier: Modifier = Modifier) {
    val color = toneColor(tone)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(color.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .border(1.dp, color.copy(alpha = 0.32f), RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        Box(
            Modifier
                .padding(top = 5.dp)
                .size(6.dp)
                .background(color, RoundedCornerShape(999.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary.copy(alpha = 0.92f),
        )
    }
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

/** Thin horizontal confidence/progress bar used in event rows. */
@Composable
fun ConfidenceBar(percent: Int, tone: Tone, modifier: Modifier = Modifier) {
    val color = toneColor(tone)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp)
            .background(BorderSubtle.copy(alpha = 0.6f), RoundedCornerShape(999.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth((percent.coerceIn(0, 100) / 100f))
                .height(4.dp)
                .background(color, RoundedCornerShape(999.dp)),
        )
    }
}

@Composable
fun VerticalSpacer(height: Dp = 12.dp) = Spacer(Modifier.height(height))
