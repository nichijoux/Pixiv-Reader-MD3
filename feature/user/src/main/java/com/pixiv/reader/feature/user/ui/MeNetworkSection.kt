package com.pixiv.reader.feature.user.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.session.NetworkProbeError
import com.pixiv.reader.core.network.session.NetworkProbeResult
import com.pixiv.reader.core.network.session.NetworkProbeTarget
import com.pixiv.reader.core.network.session.NetworkSettings
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors
import com.pixiv.reader.feature.user.R
import kotlinx.coroutines.CancellationException

private enum class NetworkFeedbackKind {
    INFO,
    SUCCESS,
    ERROR,
}

private data class NetworkFeedback(
    @param:StringRes val messageRes: Int,
    val kind: NetworkFeedbackKind,
)

@Composable
internal fun MeNetworkSection(initial: NetworkSettings, save: (NetworkSettings) -> Unit) {
    val haptic = rememberHapticCue()
    var saved by remember { mutableStateOf(initial) }
    var draft by remember { mutableStateOf(initial) }
    var feedback by remember { mutableStateOf<NetworkFeedback?>(null) }
    var testing by remember { mutableStateOf(false) }
    var testRunId by remember { mutableIntStateOf(0) }
    var probeResults by remember { mutableStateOf<List<NetworkProbeResult>?>(null) }
    var advancedExpanded by remember { mutableStateOf(initial.hasCustomAdvanced) }

    val hasUnsavedChanges = draft != saved
    val isDefaultDraft = draft == NetworkSettings()

    fun updateDraft(next: NetworkSettings) {
        draft = next
        probeResults = null
        feedback = null
    }

    LaunchedEffect(testRunId) {
        if (testRunId == 0) return@LaunchedEffect
        testing = true
        feedback = null
        probeResults = null
        try {
            probeResults = draft.probeTargets()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            feedback = NetworkFeedback(R.string.network_invalid, NetworkFeedbackKind.ERROR)
        } finally {
            testing = false
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.network_scope),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs),
        )

        Spacer(Modifier.height(Spacing.sm))

        SectionTitle(
            text = stringResource(R.string.network_mode_section),
            icon = Icons.Filled.Language,
            accent = SettingAccentBlue,
        )
        MeGroupCard {
            ConnectionModeRow(
                icon = Icons.Filled.Public,
                accent = SettingAccentBlue,
                title = stringResource(R.string.network_mode_system_title),
                subtitle = stringResource(R.string.network_mode_system_desc),
                selected = draft.proxyMode == "system",
                onSelect = {
                    val resetBypass = draft.dnsMode == "bypass" || draft.dnsMode == "preset"
                    updateDraft(
                        draft.copy(
                            proxyMode = "system",
                            dnsMode = if (resetBypass) "system" else draft.dnsMode,
                            omitSni = if (resetBypass) false else draft.omitSni,
                        ),
                    )
                },
            )
            ConnectionModeRow(
                icon = Icons.Filled.Bolt,
                accent = SettingAccentAmber,
                title = stringResource(R.string.network_mode_bypass_title),
                subtitle = stringResource(R.string.network_mode_bypass_desc),
                selected = draft.isDirectBypass,
                onSelect = {
                    updateDraft(draft.copy(proxyMode = "direct", dnsMode = "bypass", omitSni = true))
                },
            )
            AnimatedVisibility(visible = draft.isDirectBypass) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.md),
                    shape = AppShapes.card,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Text(
                        text = stringResource(R.string.network_mode_bypass_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(Spacing.md),
                    )
                }
            }
            ConnectionModeRow(
                icon = Icons.Filled.VpnKey,
                accent = SettingAccentViolet,
                title = stringResource(R.string.network_mode_proxy_title),
                subtitle = stringResource(R.string.network_mode_proxy_desc),
                selected = draft.usesExplicitProxy,
                onSelect = {
                    val protocol = if (draft.usesExplicitProxy) draft.proxyMode else "http"
                    updateDraft(draft.copy(proxyMode = protocol))
                },
            )
            AnimatedVisibility(visible = draft.usesExplicitProxy) {
                ProxyConfigPanel(
                    draft = draft,
                    onUpdate = ::updateDraft,
                )
            }
            ConnectionModeRow(
                icon = Icons.Filled.NearMe,
                accent = SettingAccentTeal,
                title = stringResource(R.string.network_mode_direct_title),
                subtitle = stringResource(R.string.network_mode_direct_desc),
                selected = draft.proxyMode == "direct" && !draft.isDirectBypass,
                onSelect = {
                    val wasBypass = draft.dnsMode == "bypass"
                    updateDraft(
                        draft.copy(
                            proxyMode = "direct",
                            dnsMode = if (wasBypass) "system" else draft.dnsMode,
                            omitSni = if (wasBypass) false else draft.omitSni,
                        ),
                    )
                    advancedExpanded = true
                },
            )
        }

        SectionSpacer()

        SectionTitle(
            text = stringResource(R.string.network_image_section),
            icon = Icons.Filled.Image,
            accent = SettingAccentTeal,
        )
        MeGroupCard {
            Column(
                modifier = Modifier.padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                OutlinedTextField(
                    value = draft.imageHost,
                    onValueChange = { updateDraft(draft.copy(imageHost = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.network_image_host)) },
                    placeholder = { Text(stringResource(R.string.network_image_host_placeholder)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    trailingIcon = if (draft.imageHost.isNotEmpty()) {
                        {
                            IconButton(onClick = { updateDraft(draft.copy(imageHost = "")) }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.network_image_clear),
                                )
                            }
                        }
                    } else {
                        null
                    },
                )
                Text(
                    text = stringResource(R.string.network_mirror_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        AnimatedVisibility(visible = !draft.usesExplicitProxy && !draft.isDirectBypass) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SectionSpacer()
                SectionTitle(
                    text = stringResource(R.string.network_advanced_section),
                    icon = Icons.Filled.Tune,
                    accent = SettingAccentAmber,
                )
                MeGroupCard {
                    MeRow(
                        icon = Icons.Filled.Tune,
                        title = stringResource(R.string.network_advanced_title),
                        subtitle = advancedSummary(draft),
                        accent = SettingAccentAmber,
                        trailing = {
                            Icon(
                                imageVector = if (advancedExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        onClick = { advancedExpanded = !advancedExpanded },
                    )
                    AnimatedVisibility(visible = advancedExpanded) {
                        AdvancedDnsTlsPanel(
                            draft = draft,
                            onUpdate = ::updateDraft,
                        )
                    }
                }
            }
        }

        SectionSpacer()

        SectionTitle(
            text = stringResource(R.string.network_test_section),
            icon = Icons.Filled.Speed,
            accent = SettingAccentGreen,
        )
        MeGroupCard {
            ProbeDiagnosticsCard(
                draft = draft,
                testing = testing,
                results = probeResults,
                onTest = { testRunId += 1 },
            )
        }

        Spacer(Modifier.height(Spacing.lg))

        val currentFeedback = feedback
        if (currentFeedback != null) {
            FeedbackBanner(currentFeedback)
            Spacer(Modifier.height(Spacing.sm))
        } else if (hasUnsavedChanges) {
            Text(
                text = stringResource(R.string.network_unsaved_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs),
            )
            Spacer(Modifier.height(Spacing.xs))
        }

        Button(
            onClick = {
                val ok = runCatching { save(draft) }.isSuccess
                if (ok) {
                    saved = draft
                    haptic(PixivHaptics.HapticCue.SUCCESS)
                    feedback = NetworkFeedback(R.string.network_saved, NetworkFeedbackKind.SUCCESS)
                } else {
                    feedback = NetworkFeedback(R.string.network_invalid, NetworkFeedbackKind.ERROR)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text(stringResource(R.string.network_save))
        }

        if (!isDefaultDraft) {
            TextButton(
                onClick = {
                    draft = NetworkSettings()
                    probeResults = null
                    advancedExpanded = false
                    feedback = NetworkFeedback(R.string.network_reset_done, NetworkFeedbackKind.INFO)
                },
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = Spacing.xs),
            ) {
                Text(stringResource(R.string.network_reset))
            }
        }
    }
}

@Composable
private fun ConnectionModeRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    MeRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        accent = accent,
        trailing = {
            RadioButton(
                selected = selected,
                onClick = onSelect,
            )
        },
        onClick = onSelect,
    )
}

@Composable
private fun ProxyConfigPanel(
    draft: NetworkSettings,
    onUpdate: (NetworkSettings) -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.md),
        shape = AppShapes.card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = stringResource(R.string.network_proxy_protocol),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PillSegmentedRow(
                options = listOf(
                    "http" to R.string.network_http,
                    "socks" to R.string.network_socks,
                ),
                selected = draft.proxyMode,
                onSelect = { onUpdate(draft.copy(proxyMode = it)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                OutlinedTextField(
                    value = draft.proxyHost,
                    onValueChange = { onUpdate(draft.copy(proxyHost = it)) },
                    modifier = Modifier.weight(1.8f),
                    label = { Text(stringResource(R.string.network_host)) },
                    placeholder = { Text(stringResource(R.string.network_host_placeholder)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    value = draft.proxyPort,
                    onValueChange = { input ->
                        onUpdate(draft.copy(proxyPort = input.filter(Char::isDigit).take(5)))
                    },
                    modifier = Modifier.weight(1f),
                    label = { Text(stringResource(R.string.network_port)) },
                    placeholder = { Text(stringResource(R.string.network_port_placeholder)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            Text(
                text = stringResource(R.string.network_proxy_dns),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AdvancedDnsTlsPanel(
    draft: NetworkSettings,
    onUpdate: (NetworkSettings) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = stringResource(R.string.network_dns_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val dnsOptions = buildList {
                add("system" to R.string.network_system)
                if (draft.dnsMode == "preset") {
                    add("preset" to R.string.network_preset)
                }
                add("doh" to R.string.network_doh)
                add("static" to R.string.network_static)
            }
            PillSegmentedRow(
                options = dnsOptions,
                selected = draft.dnsMode,
                onSelect = { mode ->
                    onUpdate(draft.copy(dnsMode = mode))
                },
                modifier = Modifier.fillMaxWidth(),
            )
            when (draft.dnsMode) {
                "preset" -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppShapes.card,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier.padding(Spacing.md),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            Text(
                                text = NetworkSettings.PRESET_HOSTS,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.network_preset_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                "doh" -> {
                    OutlinedTextField(
                        value = draft.dohUrl,
                        onValueChange = { onUpdate(draft.copy(dohUrl = it)) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.network_endpoint)) },
                        placeholder = { Text(stringResource(R.string.network_endpoint_placeholder)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                }
                "static" -> {
                    OutlinedTextField(
                        value = draft.staticHosts,
                        onValueChange = { onUpdate(draft.copy(staticHosts = it)) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.network_entries)) },
                        placeholder = { Text(stringResource(R.string.network_entries_placeholder)) },
                        minLines = 3,
                    )
                }
            }
        }
        MeSwitchRow(
            icon = Icons.Filled.Shield,
            title = stringResource(R.string.network_sni),
            subtitle = stringResource(R.string.network_sni_hint),
            checked = draft.omitSni,
            accent = SettingAccentOrange,
            onCheckedChange = { onUpdate(draft.copy(omitSni = it)) },
        )
    }
}

@Composable
private fun ProbeDiagnosticsCard(
    draft: NetworkSettings,
    testing: Boolean,
    results: List<NetworkProbeResult>?,
    onTest: () -> Unit,
) {
    val resultByTarget = results?.associateBy { it.target }.orEmpty()
    val mirrorHost = draft.imageHost.trim()

    Column(
        modifier = Modifier.padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = stringResource(R.string.network_test_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = onTest,
                enabled = !testing,
                contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.xs),
            ) {
                if (testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(Spacing.xs))
                    Text(stringResource(R.string.network_testing))
                } else {
                    Text(stringResource(R.string.network_test))
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            ProbeTargetRow(
                label = stringResource(R.string.network_api),
                hostHint = null,
                testing = testing,
                result = resultByTarget[NetworkProbeTarget.API],
            )
            ProbeTargetRow(
                label = stringResource(R.string.network_oauth),
                hostHint = null,
                testing = testing,
                result = resultByTarget[NetworkProbeTarget.OAUTH],
            )
            ProbeTargetRow(
                label = stringResource(R.string.network_image),
                hostHint = mirrorHost.takeIf { it.isNotEmpty() },
                testing = testing,
                result = resultByTarget[NetworkProbeTarget.IMAGE],
            )
        }

        if (results != null && !testing) {
            ProbeAdviceBox(draft = draft, results = results)
        }
    }
}

@Composable
private fun ProbeTargetRow(
    label: String,
    hostHint: String?,
    testing: Boolean,
    result: NetworkProbeResult?,
) {
    val successColor = MaterialTheme.extendedColors.success
    val warnColor = MaterialTheme.extendedColors.accentAmber
    val errorColor = MaterialTheme.colorScheme.error
    val neutralColor = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        when {
            testing -> CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
            )
            result == null -> Icon(
                imageVector = Icons.Filled.RadioButtonUnchecked,
                contentDescription = null,
                tint = neutralColor,
                modifier = Modifier.size(18.dp),
            )
            result.isRejectedByServer -> Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = warnColor,
                modifier = Modifier.size(18.dp),
            )
            result.isReachable -> Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = successColor,
                modifier = Modifier.size(18.dp),
            )
            else -> Icon(
                imageVector = Icons.Filled.Error,
                contentDescription = null,
                tint = errorColor,
                modifier = Modifier.size(18.dp),
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (hostHint != null) {
                Text(
                    text = hostHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = neutralColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        val (statusText, statusColor) = when {
            testing -> stringResource(R.string.network_testing) to neutralColor
            result == null -> stringResource(R.string.network_probe_idle) to neutralColor
            result.isRejectedByServer -> stringResource(R.string.network_probe_rejected, result.latencyMs) to warnColor
            result.isReachable -> stringResource(R.string.network_probe_ok, result.latencyMs) to successColor
            else -> stringResource(probeErrorLabelRes(result.error)) to errorColor
        }
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = statusColor,
        )
    }
}

@Composable
private fun ProbeAdviceBox(
    draft: NetworkSettings,
    results: List<NetworkProbeResult>,
) {
    val allOk = results.all { it.isReachable && !it.isRejectedByServer }
    val anyRejected = results.any { it.isRejectedByServer }
    val anyRefused = results.any { it.error == NetworkProbeError.CONNECTION_REFUSED }
    val anyReset = results.any { it.error == NetworkProbeError.CONNECTION_RESET }
    val apiOk = results.any { it.target == NetworkProbeTarget.API && it.isReachable && !it.isRejectedByServer }
    val imageFailed = results.any { it.target == NetworkProbeTarget.IMAGE && !it.isReachable }

    val (messageRes, toneColor) = when {
        allOk -> R.string.network_advice_all_ok to MaterialTheme.extendedColors.success
        anyRejected -> R.string.network_advice_rejected to MaterialTheme.extendedColors.accentAmber
        anyRefused && draft.usesExplicitProxy -> R.string.network_advice_proxy_refused to MaterialTheme.colorScheme.error
        apiOk && imageFailed -> R.string.network_advice_image_only_failed to MaterialTheme.extendedColors.accentAmber
        draft.isDirectBypass -> R.string.network_advice_bypass_failed to MaterialTheme.colorScheme.error
        anyReset && !draft.usesExplicitProxy -> R.string.network_advice_reset to MaterialTheme.colorScheme.error
        else -> R.string.network_advice_failed to MaterialTheme.colorScheme.error
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.card,
        color = toneColor.copy(alpha = 0.12f),
    ) {
        Text(
            text = stringResource(messageRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(Spacing.md),
        )
    }
}

@Composable
private fun FeedbackBanner(feedback: NetworkFeedback) {
    val (bgColor, textColor) = when (feedback.kind) {
        NetworkFeedbackKind.SUCCESS ->
            MaterialTheme.extendedColors.success.copy(alpha = 0.12f) to MaterialTheme.colorScheme.onSurface
        NetworkFeedbackKind.ERROR ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        NetworkFeedbackKind.INFO ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurface
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.card,
        color = bgColor,
    ) {
        Text(
            text = stringResource(feedback.messageRes),
            style = MaterialTheme.typography.bodySmall,
            color = textColor,
            modifier = Modifier.padding(Spacing.md),
        )
    }
}

@Composable
private fun advancedSummary(draft: NetworkSettings): String {
    if (!draft.hasCustomAdvanced) {
        return stringResource(R.string.network_advanced_summary_default)
    }
    val parts = buildList {
        when (draft.dnsMode) {
            "preset" -> add(stringResource(R.string.network_preset))
            "doh" -> add(stringResource(R.string.network_doh))
            "static" -> add(stringResource(R.string.network_static))
        }
        if (draft.omitSni) {
            add(stringResource(R.string.network_advanced_summary_sni))
        }
    }
    return parts.joinToString(" · ")
}

@StringRes
private fun probeErrorLabelRes(error: NetworkProbeError?): Int = when (error) {
    NetworkProbeError.TIMEOUT -> R.string.network_err_timeout
    NetworkProbeError.CONNECTION_RESET -> R.string.network_err_reset
    NetworkProbeError.CONNECTION_REFUSED -> R.string.network_err_refused
    NetworkProbeError.DNS_FAILED -> R.string.network_err_dns
    NetworkProbeError.TLS_FAILED -> R.string.network_err_tls
    NetworkProbeError.NETWORK_ERROR, null -> R.string.network_err_generic
}
