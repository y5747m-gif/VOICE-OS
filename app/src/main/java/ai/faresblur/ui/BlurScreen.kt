package ai.faresblur.ui

import android.app.Activity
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.faresblur.R
import ai.faresblur.core.BlurLevel
import ai.faresblur.core.ImageSensitivity
import ai.faresblur.shield.BlurOverlay
import ai.faresblur.shield.ProtectionManager
import ai.faresblur.shield.ScreenBlurService
import ai.faresblur.shield.ShieldStore

/**
 * The blur tab: it owns the screen-sharing layer (the frozen blurred screen the
 * guard draws over blocked content) and the optional on-screen image check.
 */
@Composable
internal fun BlurScreen(
    activity: Activity,
    store: ShieldStore,
    onRequestScreenCapture: () -> Unit,
    navigate: (Page) -> Unit,
) {
    val cfg by store.state.collectAsStateWithLifecycle()
    var refresh by remember { mutableIntStateOf(0) }
    var overlayMissing by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    val overlay = remember(refresh) { ProtectionManager.canDrawOverlays(activity) }
    val guardRunning = remember(refresh) { ScreenBlurService.running }
    val accessibility = remember(refresh) { ProtectionManager.isAccessibilityEnabled(activity) }

    ScrollPage {
        PageHeading(
            stringResource(R.string.blur_kicker),
            stringResource(R.string.blur_title),
            stringResource(R.string.blur_intro),
        )

        Panel {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TileIcon(Glyph.SCREEN, boxSize = 56.dp)
                Column {
                    Kicker(
                        stringResource(if (guardRunning) R.string.blur_status_on else R.string.blur_status_off),
                        if (guardRunning) LocalBlurColors.current.green else LocalBlurColors.current.amber,
                    )
                    Text(stringResource(R.string.blur_title), style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(levelTitle(cfg.blurLevel)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SettingToggle(
                stringResource(R.string.blur_layer_toggle),
                stringResource(R.string.blur_layer_detail),
                cfg.blurEnabled,
            ) { on ->
                store.update { it.copy(blurEnabled = on) }
                if (on) {
                    onRequestScreenCapture()
                } else {
                    ProtectionManager.stopBlur(activity)
                }
                refresh++
            }
            if (cfg.blurEnabled || cfg.imageScanEnabled) {
                HorizontalDivider(color = LocalBlurColors.current.line)
                Button(onClick = onRequestScreenCapture, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (guardRunning) R.string.blur_capture_again else R.string.blur_capture_start))
                }
                Text(
                    stringResource(R.string.blur_capture_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!accessibility) {
                Notice(Glyph.ALERT, stringResource(R.string.blur_needs_monitor), emphasized = true)
                TextButton(onClick = { navigate(Page.SHIELD) }) { Text(stringResource(R.string.nav_shield)) }
            }
        }

        Panel {
            SectionTitle(stringResource(R.string.blur_strength_title), stringResource(R.string.blur_strength_detail))
            Column(Modifier.selectableGroup()) {
                BlurLevel.entries.forEach { level ->
                    ChoiceRow(
                        title = stringResource(levelTitle(level)),
                        detail = stringResource(levelDetail(level)),
                        selected = cfg.blurLevel == level,
                    ) { store.update { it.copy(blurLevel = level) } }
                }
            }
            HorizontalDivider(color = LocalBlurColors.current.line)
            Button(
                enabled = overlay,
                onClick = {
                    BlurOverlay.preview(activity)
                    if (!overlay) overlayMissing = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.blur_preview_action)) }
            Text(
                stringResource(R.string.blur_preview_detail),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (overlayMissing || !overlay) {
                Notice(Glyph.ALERT, stringResource(R.string.blur_preview_needs_overlay), emphasized = !overlay)
            }
        }

        Panel {
            SectionTitle(stringResource(R.string.blur_scan_title), stringResource(R.string.blur_scan_detail))
            SettingToggle(
                stringResource(R.string.blur_scan_toggle),
                stringResource(R.string.blur_scan_toggle_detail),
                cfg.imageScanEnabled,
            ) { on ->
                store.update { it.copy(imageScanEnabled = on) }
                if (on) onRequestScreenCapture() else if (!cfg.blurEnabled) ProtectionManager.stopBlur(activity)
                refresh++
            }
            if (cfg.imageScanEnabled) {
                HorizontalDivider(color = LocalBlurColors.current.line)
                Kicker(stringResource(R.string.shield_sensitivity_title))
                Column(Modifier.selectableGroup()) {
                    SensitivityRow(
                        stringResource(R.string.shield_sens_sensitive),
                        stringResource(R.string.shield_sens_sensitive_detail),
                        cfg.sensitivity == ImageSensitivity.SENSITIVE,
                    ) { store.update { it.copy(sensitivity = ImageSensitivity.SENSITIVE) } }
                    SensitivityRow(
                        stringResource(R.string.shield_sens_balanced),
                        stringResource(R.string.shield_sens_balanced_detail),
                        cfg.sensitivity == ImageSensitivity.BALANCED,
                    ) { store.update { it.copy(sensitivity = ImageSensitivity.BALANCED) } }
                    SensitivityRow(
                        stringResource(R.string.shield_sens_lenient),
                        stringResource(R.string.shield_sens_lenient_detail),
                        cfg.sensitivity == ImageSensitivity.LENIENT,
                    ) { store.update { it.copy(sensitivity = ImageSensitivity.LENIENT) } }
                }
            }
        }

        Panel {
            SectionTitle(stringResource(R.string.blur_limits_title))
            Notice(Glyph.INFO, stringResource(R.string.blur_limits))
            TextButton(onClick = { navigate(Page.ABOUT) }) { Text(stringResource(R.string.nav_about)) }
        }
    }
}

private fun levelTitle(level: BlurLevel): Int = when (level) {
    BlurLevel.LIGHT -> R.string.blur_level_light
    BlurLevel.MEDIUM -> R.string.blur_level_medium
    BlurLevel.STRONG -> R.string.blur_level_strong
}

private fun levelDetail(level: BlurLevel): Int = when (level) {
    BlurLevel.LIGHT -> R.string.blur_level_light_detail
    BlurLevel.MEDIUM -> R.string.blur_level_medium_detail
    BlurLevel.STRONG -> R.string.blur_level_strong_detail
}

@Composable
private fun ChoiceRow(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RadioButton(selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SensitivityRow(title: String, detail: String, selected: Boolean, onClick: () -> Unit) =
    ChoiceRow(title, detail, selected, onClick)
