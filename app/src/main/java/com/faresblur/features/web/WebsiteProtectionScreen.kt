package com.faresblur.features.web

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.faresblur.R
import com.faresblur.features.AppViewModel
import com.faresblur.features.components.FaresBackground
import com.faresblur.features.components.GhostButton
import com.faresblur.features.components.GlassCard
import com.faresblur.features.components.InfoBanner
import com.faresblur.features.components.SectionHeader
import com.faresblur.features.components.SettingSwitchRow
import com.faresblur.features.components.StatusPill
import com.faresblur.features.components.Tone
import com.faresblur.features.formatTimestamp
import com.faresblur.features.theme.AccentSecondary
import com.faresblur.features.theme.TextPrimary
import com.faresblur.features.theme.TextSecondary
import com.faresblur.permissions.PermissionManager
import androidx.compose.ui.platform.LocalContext

@Composable
fun WebsiteProtectionScreen(viewModel: AppViewModel) {
    val settings by viewModel.settings.collectAsState()
    val vpnActive by viewModel.vpnActive.collectAsState()
    val blocklistSize by viewModel.blocklistSize.collectAsState()
    val context = LocalContext.current
    var domainInput by remember { mutableStateOf("") }

    val privateDns = remember { PermissionManager.isPrivateDnsLikelyEnabled(context) }

    FaresBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = stringResource(R.string.web_title),
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.web_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )

            Spacer(Modifier.height(16.dp))
            SectionHeader(title = stringResource(R.string.web_domain_filter))
            GlassCard(accent = if (vpnActive) AccentSecondary.copy(alpha = 0.6f) else com.faresblur.features.theme.BorderSubtle) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            if (vpnActive) R.string.web_vpn_active else R.string.web_vpn_inactive,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(
                        text = stringResource(if (vpnActive) R.string.common_on else R.string.common_off),
                        tone = if (vpnActive) Tone.POSITIVE else Tone.NEUTRAL,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.web_blocklist_size, blocklistSize),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        R.string.web_last_update,
                        if (settings.blocklistLastUpdatedMillis == 0L) {
                            stringResource(R.string.web_never_updated)
                        } else {
                            formatTimestamp(settings.blocklistLastUpdatedMillis)
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) {
                        GhostButton(
                            text = stringResource(if (vpnActive) R.string.common_disable else R.string.common_enable),
                            tone = if (vpnActive) Tone.NEUTRAL else Tone.ACCENT,
                            onClick = { viewModel.toggleVpn(!vpnActive) },
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        GhostButton(
                            text = stringResource(R.string.web_update_now),
                            tone = Tone.ACCENT,
                            onClick = viewModel::updateBlocklist,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            SettingSwitchRow(
                title = stringResource(R.string.web_adult_blocking),
                description = stringResource(R.string.web_search_hint),
                checked = settings.websiteFilteringEnabled,
                onCheckedChange = { enabled ->
                    viewModel.updateSettings { it.copy(websiteFilteringEnabled = enabled) }
                    if (enabled) viewModel.toggleVpn(true)
                },
            )
            SettingSwitchRow(
                title = stringResource(R.string.web_safesearch),
                description = stringResource(R.string.web_safesearch_hint),
                checked = settings.safeSearchEnabled,
                onCheckedChange = { enabled ->
                    viewModel.updateSettings { it.copy(safeSearchEnabled = enabled) }
                },
            )
            SettingSwitchRow(
                title = stringResource(R.string.web_search_protection),
                description = stringResource(R.string.web_search_hint),
                checked = settings.searchProtectionEnabled,
                onCheckedChange = { enabled ->
                    viewModel.updateSettings { it.copy(searchProtectionEnabled = enabled) }
                },
            )

            if (privateDns) {
                Spacer(Modifier.height(12.dp))
                InfoBanner(text = stringResource(R.string.web_private_dns_on), tone = Tone.WARNING)
                Spacer(Modifier.height(8.dp))
                GhostButton(
                    text = stringResource(R.string.web_open_private_dns),
                    tone = Tone.WARNING,
                    onClick = viewModel::openPrivateDnsSettings,
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionHeader(
                title = stringResource(R.string.web_custom_blocklist),
                trailing = settings.customBlockedDomains.size.toString(),
            )
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = domainInput,
                        onValueChange = { domainInput = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text(stringResource(R.string.web_add_domain)) },
                        placeholder = { Text(stringResource(R.string.web_domain_hint)) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done,
                        ),
                    )
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    TextButton(
                        onClick = {
                            if (viewModel.addCustomDomain(domainInput)) domainInput = ""
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.common_add),
                            color = AccentSecondary,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (settings.customBlockedDomains.isEmpty()) {
                    Text(
                        text = stringResource(R.string.web_no_custom),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                } else {
                    settings.customBlockedDomains.take(40).forEach { domain ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = domain,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { viewModel.removeCustomDomain(domain) }) {
                                Text(
                                    text = stringResource(R.string.common_remove),
                                    color = com.faresblur.features.theme.ToneDanger,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            InfoBanner(text = stringResource(R.string.web_dns_note), tone = Tone.NEUTRAL)
            Spacer(Modifier.height(28.dp))
        }
    }
}
