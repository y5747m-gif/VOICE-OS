package ai.voiceos.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.voiceos.R
import ai.voiceos.core.BlockCategory
import ai.voiceos.core.DomainRules
import ai.voiceos.core.ImageSensitivity
import ai.voiceos.shield.ProtectionManager
import ai.voiceos.shield.ScreenScanService
import ai.voiceos.shield.ShieldAppOption
import ai.voiceos.shield.ShieldStore
import ai.voiceos.shield.ShieldVpnService
import java.text.DateFormat
import java.util.Date

private enum class PinAction { TURN_OFF, SET, CHANGE_VERIFY, REMOVE_VERIFY }

@Composable
internal fun ShieldScreen(
    activity: Activity,
    store: ShieldStore,
    onRequestVpn: () -> Unit,
    onRequestScreenCapture: () -> Unit,
    navigate: (Page) -> Unit,
) {
    val cfg by store.state.collectAsStateWithLifecycle()
    val eventFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    var refresh by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    val accessibility = remember(refresh) { ProtectionManager.isAccessibilityEnabled(activity) }
    val overlay = remember(refresh) { ProtectionManager.canDrawOverlays(activity) }
    val usage = remember(refresh) { ProtectionManager.usageAccessGranted(activity) }
    val vpnConsent = remember(refresh) { ProtectionManager.vpnConsentGranted(activity) }
    val notifications = remember(refresh) { ProtectionManager.notificationsGranted(activity) }
    val battery = remember(refresh) { ProtectionManager.batteryExemptionGranted(activity) }
    val vpnRunning = remember(refresh, cfg.masterEnabled) { ShieldVpnService.running }
    val scanRunning = remember(refresh, cfg.imageScanEnabled) { ScreenScanService.running }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { refresh++ }

    fun openSettings(intent: Intent) {
        runCatching { activity.startActivity(intent) }
        refresh++
    }

    var pinAction by remember { mutableStateOf<PinAction?>(null) }
    var imageNeedsOverlay by remember { mutableStateOf(false) }
    var pickerOpen by remember { mutableStateOf(false) }
    var appQuery by remember { mutableStateOf("") }
    var clearConfirm by remember { mutableStateOf(false) }
    val installedApps = remember { ProtectionManager.installedLauncherApps(activity) }

    ScrollPage {
        PageHeading(
            stringResource(R.string.shield_kicker),
            stringResource(R.string.shield_title),
            stringResource(R.string.shield_intro),
        )

        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TileIcon(Glyph.SHIELD, boxSize = 56.dp)
                Column {
                    Kicker(
                        stringResource(if (cfg.masterEnabled) R.string.shield_status_on else R.string.shield_status_off),
                        if (cfg.masterEnabled) LocalVoiceColors.current.green else LocalVoiceColors.current.amber,
                    )
                    Text(stringResource(R.string.shield_title), style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(if (vpnRunning) R.string.shield_vpn_running else R.string.shield_vpn_not_running),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SettingToggle(
                stringResource(R.string.shield_master_toggle),
                stringResource(R.string.shield_master_detail),
                cfg.masterEnabled,
            ) { on ->
                if (on) {
                    ProtectionManager.setMasterEnabled(activity, enabled = true)
                } else if (cfg.hasPin) {
                    pinAction = PinAction.TURN_OFF
                } else {
                    ProtectionManager.setMasterEnabled(activity, enabled = false)
                }
                refresh++
            }
            HorizontalDivider(color = LocalVoiceColors.current.line)
            Text(
                stringResource(R.string.shield_blocked_total, cfg.blockedCount),
                style = MaterialTheme.typography.bodyMedium,
            )
            cfg.events.firstOrNull()?.let { last ->
                val whenText = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                    .format(Date(last.atMillis))
                Text(
                    stringResource(R.string.shield_last_block, whenText),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Notice(Glyph.EYE, stringResource(R.string.shield_privacy_note))

        Panel {
            SectionTitle(stringResource(R.string.shield_permissions_title))
            PermissionRow(
                Glyph.EYE, stringResource(R.string.shield_perm_accessibility),
                stringResource(R.string.shield_perm_accessibility_detail), accessibility,
            ) { openSettings(ProtectionManager.accessibilitySettingsIntent()) }
            PermissionRow(
                Glyph.SHIELD, stringResource(R.string.shield_perm_vpn),
                stringResource(R.string.shield_perm_vpn_detail), vpnConsent,
            ) { onRequestVpn() }
            PermissionRow(
                Glyph.SCREEN, stringResource(R.string.shield_perm_overlay),
                stringResource(R.string.shield_perm_overlay_detail), overlay,
            ) { openSettings(ProtectionManager.overlaySettingsIntent(activity)) }
            PermissionRow(
                Glyph.HISTORY, stringResource(R.string.shield_perm_usage),
                stringResource(R.string.shield_perm_usage_detail), usage, optional = true,
            ) { openSettings(ProtectionManager.usageAccessSettingsIntent()) }
            PermissionRow(
                Glyph.SOUND, stringResource(R.string.shield_perm_notifications),
                stringResource(R.string.shield_perm_notifications_detail), notifications,
            ) { notificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
            PermissionRow(
                Glyph.BATTERY, stringResource(R.string.shield_perm_battery),
                stringResource(R.string.shield_perm_battery_detail), battery, optional = true,
            ) { openSettings(ProtectionManager.batterySettingsIntent(activity)) }
            PermissionRow(
                Glyph.CAMERA, stringResource(R.string.shield_perm_screen),
                stringResource(R.string.shield_perm_screen_detail), scanRunning, optional = true,
            ) { onRequestScreenCapture() }
        }

        Panel {
            SectionTitle(stringResource(R.string.shield_layers_title))
            SettingToggle(
                stringResource(R.string.shield_layer_dns),
                stringResource(R.string.shield_layer_dns_detail),
                cfg.dnsEnabled,
            ) { on ->
                store.update { it.copy(dnsEnabled = on) }
                if (on) {
                    if (cfg.masterEnabled) {
                        if (ProtectionManager.vpnConsentGranted(activity)) ProtectionManager.startVpn(activity)
                        else onRequestVpn()
                    }
                } else {
                    ProtectionManager.stopVpn(activity)
                }
                refresh++
            }
            HorizontalDivider(color = LocalVoiceColors.current.line)
            SettingToggle(
                stringResource(R.string.shield_layer_monitor),
                stringResource(R.string.shield_layer_monitor_detail),
                cfg.monitorEnabled,
            ) { on -> store.update { it.copy(monitorEnabled = on) } }
            HorizontalDivider(color = LocalVoiceColors.current.line)
            SettingToggle(
                stringResource(R.string.shield_layer_image),
                stringResource(R.string.shield_layer_image_detail),
                cfg.imageScanEnabled,
            ) { on ->
                if (on) {
                    if (!overlay) {
                        imageNeedsOverlay = true
                    } else {
                        imageNeedsOverlay = false
                        store.update { it.copy(imageScanEnabled = true) }
                        if (cfg.masterEnabled) onRequestScreenCapture()
                    }
                } else {
                    imageNeedsOverlay = false
                    store.update { it.copy(imageScanEnabled = false) }
                    activity.stopService(Intent(activity, ScreenScanService::class.java))
                }
                refresh++
            }
            if (imageNeedsOverlay) {
                Notice(Glyph.ALERT, stringResource(R.string.shield_perm_overlay_detail), emphasized = true)
            }
            if (cfg.imageScanEnabled) {
                SectionTitle(stringResource(R.string.shield_sensitivity_title))
                Column(Modifier.selectableGroup()) {
                    SensitivityChoice(
                        stringResource(R.string.shield_sens_sensitive),
                        stringResource(R.string.shield_sens_sensitive_detail),
                        cfg.sensitivity == ImageSensitivity.SENSITIVE,
                    ) { store.update { it.copy(sensitivity = ImageSensitivity.SENSITIVE) } }
                    SensitivityChoice(
                        stringResource(R.string.shield_sens_balanced),
                        stringResource(R.string.shield_sens_balanced_detail),
                        cfg.sensitivity == ImageSensitivity.BALANCED,
                    ) { store.update { it.copy(sensitivity = ImageSensitivity.BALANCED) } }
                    SensitivityChoice(
                        stringResource(R.string.shield_sens_lenient),
                        stringResource(R.string.shield_sens_lenient_detail),
                        cfg.sensitivity == ImageSensitivity.LENIENT,
                    ) { store.update { it.copy(sensitivity = ImageSensitivity.LENIENT) } }
                }
            }
        }

        Panel {
            SectionTitle(stringResource(R.string.shield_apps_title), stringResource(R.string.shield_apps_detail))
            if (cfg.blockedApps.isEmpty()) {
                Text(
                    stringResource(R.string.shield_apps_none),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val labels = installedApps.associate { it.packageName to it.label }
                Text(
                    cfg.blockedApps.sorted().joinToString("\n") { pkg -> labels[pkg] ?: pkg },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Button(onClick = { pickerOpen = !pickerOpen }) { Text(stringResource(R.string.shield_apps_pick)) }
            if (pickerOpen) {
                OutlinedTextField(
                    appQuery, { appQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.shield_apps_search)) },
                    singleLine = true, shape = InsetShape,
                )
                val query = appQuery.trim().lowercase()
                val filtered = installedApps.filter {
                    query.isEmpty() || it.label.lowercase().contains(query) || it.packageName.contains(query)
                }
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(filtered, key = { it.packageName }) { option ->
                        ShieldAppRow(option, option.packageName in cfg.blockedApps) { selected ->
                            store.update { current ->
                                current.copy(
                                    blockedApps = if (selected) current.blockedApps + option.packageName
                                    else current.blockedApps - option.packageName,
                                )
                            }
                        }
                    }
                }
            }
        }

        Panel {
            SectionTitle(stringResource(R.string.shield_domains_title), stringResource(R.string.shield_domains_detail))
            EditableStringList(
                items = cfg.blockedDomains,
                hint = stringResource(R.string.shield_domain_hint),
                validate = { DomainRules.normalize(it) != null },
                errorText = stringResource(R.string.shield_domain_invalid),
                onAdd = { value ->
                    DomainRules.normalize(value)?.let { normalized ->
                        store.update { it.copy(blockedDomains = it.blockedDomains + normalized) }
                    }
                },
                onRemove = { value -> store.update { it.copy(blockedDomains = it.blockedDomains - value) } },
            )
            HorizontalDivider(color = LocalVoiceColors.current.line)
            SectionTitle(stringResource(R.string.shield_allowed_title), stringResource(R.string.shield_allowed_detail))
            EditableStringList(
                items = cfg.allowedDomains,
                hint = stringResource(R.string.shield_domain_hint),
                validate = { DomainRules.normalize(it) != null },
                errorText = stringResource(R.string.shield_domain_invalid),
                onAdd = { value ->
                    DomainRules.normalize(value)?.let { normalized ->
                        store.update { it.copy(allowedDomains = it.allowedDomains + normalized) }
                    }
                },
                onRemove = { value -> store.update { it.copy(allowedDomains = it.allowedDomains - value) } },
            )
        }

        Panel {
            SectionTitle(stringResource(R.string.shield_keywords_title), stringResource(R.string.shield_keywords_detail))
            EditableStringList(
                items = cfg.blockedKeywords,
                hint = stringResource(R.string.shield_keyword_hint),
                validate = { it.trim().isNotEmpty() && it.trim().length <= 40 },
                errorText = stringResource(R.string.shield_keyword_hint),
                onAdd = { value -> store.update { it.copy(blockedKeywords = it.blockedKeywords + value.trim()) } },
                onRemove = { value -> store.update { it.copy(blockedKeywords = it.blockedKeywords - value) } },
            )
        }

        Panel {
            SectionTitle(stringResource(R.string.shield_events_title))
            if (cfg.events.isEmpty()) {
                Text(
                    stringResource(R.string.shield_events_empty),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(R.string.shield_events_empty_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                cfg.events.take(20).forEach { event ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TileIcon(
                            when (event.category) {
                                BlockCategory.APP -> Glyph.SCREEN
                                BlockCategory.DOMAIN -> Glyph.WIFI
                                BlockCategory.TEXT -> Glyph.EYE
                                BlockCategory.IMAGE -> Glyph.CAMERA
                            },
                            boxSize = 34.dp,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(
                                    when (event.category) {
                                        BlockCategory.APP -> R.string.shield_cat_app
                                        BlockCategory.DOMAIN -> R.string.shield_cat_domain
                                        BlockCategory.TEXT -> R.string.shield_cat_text
                                        BlockCategory.IMAGE -> R.string.shield_cat_image
                                    },
                                ) + if (event.label.isBlank()) "" else " · ${event.label}",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                eventFormat.format(Date(event.atMillis)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                TextButton(onClick = { clearConfirm = true }) {
                    Mark(Glyph.TRASH, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                    Text("  " + stringResource(R.string.shield_clear_log), color = MaterialTheme.colorScheme.error)
                }
            }
        }

        Panel {
            SectionTitle(stringResource(R.string.shield_pin_title), stringResource(R.string.shield_pin_detail))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cfg.hasPin) {
                    Button(onClick = { pinAction = PinAction.CHANGE_VERIFY }) {
                        Text(stringResource(R.string.shield_pin_change))
                    }
                    OutlinedButton(onClick = { pinAction = PinAction.REMOVE_VERIFY }) {
                        Text(stringResource(R.string.shield_pin_remove))
                    }
                } else {
                    Button(onClick = { pinAction = PinAction.SET }) { Text(stringResource(R.string.shield_pin_set)) }
                }
            }
        }

        Panel {
            SectionTitle(stringResource(R.string.shield_limits_title))
            Notice(Glyph.INFO, stringResource(R.string.shield_limits))
            TextButton(onClick = { navigate(Page.ABOUT) }) { Text(stringResource(R.string.nav_about)) }
        }
    }

    when (pinAction) {
        PinAction.TURN_OFF -> PinDialog(
            title = stringResource(R.string.shield_pin_title),
            label = stringResource(R.string.shield_pin_current_label),
            setMode = false,
            wrongText = stringResource(R.string.shield_pin_wrong),
            invalidText = stringResource(R.string.shield_pin_invalid),
            onDismiss = { pinAction = null },
        ) { pin ->
            val ok = store.verifyPin(pin)
            if (ok) {
                ProtectionManager.setMasterEnabled(activity, enabled = false)
                pinAction = null
                refresh++
            }
            ok
        }
        PinAction.SET -> PinDialog(
            title = stringResource(R.string.shield_pin_title),
            label = stringResource(R.string.shield_pin_new_label),
            setMode = true,
            wrongText = stringResource(R.string.shield_pin_wrong),
            invalidText = stringResource(R.string.shield_pin_invalid),
            onDismiss = { pinAction = null },
        ) { pin ->
            store.setPin(pin)
            pinAction = null
            true
        }
        PinAction.CHANGE_VERIFY -> PinDialog(
            title = stringResource(R.string.shield_pin_title),
            label = stringResource(R.string.shield_pin_current_label),
            setMode = false,
            wrongText = stringResource(R.string.shield_pin_wrong),
            invalidText = stringResource(R.string.shield_pin_invalid),
            onDismiss = { pinAction = null },
        ) { pin ->
            val ok = store.verifyPin(pin)
            if (ok) pinAction = PinAction.SET
            ok
        }
        PinAction.REMOVE_VERIFY -> PinDialog(
            title = stringResource(R.string.shield_pin_title),
            label = stringResource(R.string.shield_pin_current_label),
            setMode = false,
            wrongText = stringResource(R.string.shield_pin_wrong),
            invalidText = stringResource(R.string.shield_pin_invalid),
            onDismiss = { pinAction = null },
        ) { pin ->
            val ok = store.verifyPin(pin)
            if (ok) {
                store.clearPin()
                pinAction = null
            }
            ok
        }
        null -> Unit
    }

    if (clearConfirm) {
        AlertDialog(
            onDismissRequest = { clearConfirm = false },
            icon = { Mark(Glyph.TRASH, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.shield_clear_log)) },
            text = { Text(stringResource(R.string.shield_clear_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = { clearConfirm = false; store.clearEvents() },
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) { Text(stringResource(R.string.confirm_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { clearConfirm = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun PermissionRow(
    glyph: Glyph,
    title: String,
    detail: String,
    granted: Boolean,
    optional: Boolean = false,
    onAction: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            TileIcon(glyph)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Kicker(
                    stringResource(if (granted) R.string.permission_granted else R.string.permission_not_granted) +
                        if (optional) " · " + stringResource(R.string.shield_optional) else "",
                    if (granted) LocalVoiceColors.current.green else LocalVoiceColors.current.amber,
                )
                if (!granted) {
                    Button(onClick = onAction) { Text(stringResource(R.string.shield_grant)) }
                }
            }
        }
        HorizontalDivider(color = LocalVoiceColors.current.line)
    }
}

@Composable
private fun SensitivityChoice(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RadioButton(selected, onClick = null)
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                detail, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ShieldAppRow(option: ShieldAppOption, selected: Boolean, toggle: (Boolean) -> Unit) {
    val ink = LocalVoiceColors.current
    Surface(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        shape = InsetShape, color = ink.panel, border = BorderStroke(1.dp, ink.line),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 54.dp)
                .toggleable(value = selected, role = Role.Checkbox, onValueChange = toggle)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(option.label, style = MaterialTheme.typography.titleMedium)
                Text(
                    option.packageName, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Checkbox(checked = selected, onCheckedChange = null)
        }
    }
}

@Composable
private fun EditableStringList(
    items: Set<String>,
    hint: String,
    validate: (String) -> Boolean,
    errorText: String,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var draft by remember(items) { mutableStateOf("") }
    var error by remember(items) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            draft, { draft = it; error = false },
            modifier = Modifier.weight(1f),
            label = { Text(hint) },
            isError = error,
            singleLine = true, shape = InsetShape,
            supportingText = { if (error) Text(errorText) else Text("") },
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        )
        Button(
            enabled = draft.isNotBlank(),
            onClick = {
                val value = draft.trim()
                if (validate(value)) onAdd(value) else error = true
            },
        ) { Text(stringResource(R.string.shield_add)) }
    }
    items.sorted().forEach { item ->
        Row(
            Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(item, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { onRemove(item) }) {
                Mark(Glyph.TRASH, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                Text("  " + stringResource(R.string.shield_remove_item), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun PinDialog(
    title: String,
    label: String,
    setMode: Boolean,
    wrongText: String,
    invalidText: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Boolean,
) {
    var value by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Mark(Glyph.LOCK) },
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value, { value = it; error = null },
                label = { Text(label) },
                isError = error != null,
                supportingText = { error?.let { Text(it) } ?: Text("") },
                singleLine = true, shape = InsetShape,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    autoCorrectEnabled = false,
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val formatOk = value.all { it.isDigit() } && value.length in 4..8
                if (setMode && !formatOk) {
                    error = invalidText
                } else if (!onSubmit(value)) {
                    error = wrongText
                }
            }) { Text(stringResource(R.string.shield_action_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
