package com.pixiv.reader.feature.user.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.session.NetworkForm
import com.pixiv.reader.core.network.session.InvalidNetworkForm
import com.pixiv.reader.core.network.session.NetworkProbeError
import com.pixiv.reader.core.network.session.NetworkProbeResult
import com.pixiv.reader.core.network.session.NetworkProbeTarget
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

internal fun Exception.networkFailure(fallback: UiStringId) = MeDraftFeedback(
    if (this is InvalidNetworkForm) Res.string.network_invalid else fallback,
    MeDraftFeedbackKind.ERROR,
)

@Composable
fun MeNetworkLayout(
    initial: NetworkForm,
    draft: NetworkForm,
    onDraftChange: (NetworkForm, NetworkForm?) -> Unit,
    save: suspend (NetworkForm) -> Unit,
    probe: suspend (NetworkForm) -> List<NetworkProbeResult>,
) {
    val haptic = rememberHapticCue()
    var feedback by remember { mutableStateOf<MeDraftFeedback?>(null) }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val currentDraft by rememberUpdatedState(draft)
    var testing by remember { mutableStateOf<NetworkForm?>(null) }
    var probeResults by remember { mutableStateOf<List<NetworkProbeResult>?>(null) }

    val hasUnsavedChanges = draft.changedFrom(initial)
    val isDefaultDraft = draft == NetworkForm()

    fun updateDraft(next: NetworkForm) {
        testing = null
        // 写入期间改回旧选项也是一次新编辑，不能按旧配置清掉草稿。
        onDraftChange(next, initial.takeUnless { saving })
        probeResults = null
        feedback = null
    }

    LaunchedEffect(testing) {
        val request = testing ?: return@LaunchedEffect
        feedback = null
        probeResults = null
        try {
            val results = probe(request)
            if (testing === request) probeResults = results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (testing !== request) return@LaunchedEffect
            haptic(PixivHaptics.HapticCue.REJECT)
            feedback = e.networkFailure(Res.string.network_err_generic)
        } finally {
            if (testing === request) testing = null
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(
            text = stringResource(Res.string.network_mode_section),
            icon = Icons.Filled.Language,
            accent = SettingAccentBlue,
        )
        MeGroupCard {
            ConnectionModeRow(
                icon = Icons.Filled.Public,
                accent = SettingAccentBlue,
                title = stringResource(Res.string.network_mode_system_title),
                subtitle = stringResource(Res.string.network_mode_system_desc),
                selected = draft.proxyMode == "system",
                onSelect = { updateDraft(draft.copy(proxyMode = "system")) },
            )
            ConnectionModeRow(
                icon = Icons.Filled.VpnKey,
                accent = SettingAccentViolet,
                title = stringResource(Res.string.network_mode_proxy_title),
                subtitle = stringResource(Res.string.network_mode_proxy_desc),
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
        }

        SectionSpacer()

        SectionTitle(
            text = stringResource(Res.string.network_image_section),
            icon = Icons.Filled.Image,
            accent = SettingAccentTeal,
        )
        MeGroupCard {
            Column(
                modifier = Modifier.padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                PixivTextField(
                    value = draft.imageHost,
                    onValueChange = { updateDraft(draft.copy(imageHost = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(Res.string.network_image_host),
                    placeholder = stringResource(Res.string.network_image_host_placeholder),
                    showClear = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                Text(
                    text = stringResource(Res.string.network_mirror_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionSpacer()

        SectionTitle(
            text = stringResource(Res.string.network_test_section),
            icon = Icons.Filled.Speed,
            accent = SettingAccentGreen,
        )
        MeGroupCard {
            ProbeDiagnosticsCard(
                draft = draft,
                testing = testing != null,
                results = probeResults,
                onTest = { testing = draft }
            )
        }

        Spacer(Modifier.height(Spacing.lg))

        MeDraftActionBar(
            hasUnsavedChanges = hasUnsavedChanges && !saving,
            showReset = !isDefaultDraft,
            feedback = feedback,
            onSave = saveDraft@{
                if (saving) return@saveDraft
                val requested = draft
                saving = true
                scope.launch {
                    try {
                        save(requested)
                        if (currentDraft.changedFrom(requested)) return@launch
                        haptic(PixivHaptics.HapticCue.SUCCESS)
                        feedback = MeDraftFeedback(Res.string.network_saved, MeDraftFeedbackKind.SUCCESS)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (currentDraft != requested) return@launch
                        haptic(PixivHaptics.HapticCue.REJECT)
                        feedback = e.networkFailure(Res.string.network_save_failed)
                    } finally {
                        saving = false
                    }
                }
            },
            onReset = {
                val defaults = NetworkForm()
                updateDraft(defaults)
                if (initial != defaults) feedback = MeDraftFeedback(Res.string.network_reset_done, MeDraftFeedbackKind.INFO)
            },
        )

        Text(
            text = stringResource(Res.string.network_scope),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.md, start = Spacing.xs, end = Spacing.xs),
        )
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
            // 置空 onClick 让整行统一承载 pressScale 与触觉，避免点击圆圈绕过反馈
            RadioButton(
                selected = selected,
                onClick = null,
            )
        },
        onClick = onSelect,
    )
}

@Composable
private fun ProxyConfigPanel(
    draft: NetworkForm,
    onUpdate: (NetworkForm) -> Unit,
) {
    MeConfigPanel {
        Text(
            text = stringResource(Res.string.network_proxy_protocol),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PillSegmentedRow(
            options = listOf(
                "http" to Res.string.network_http,
                "socks" to Res.string.network_socks,
            ),
            selected = draft.proxyMode,
            onSelect = { onUpdate(draft.copy(proxyMode = it)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            PixivTextField(
                value = draft.proxyHost,
                onValueChange = { onUpdate(draft.copy(proxyHost = it)) },
                modifier = Modifier.weight(1.8f),
                label = stringResource(Res.string.network_host),
                placeholder = "127.0.0.1",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            PixivTextField(
                value = draft.proxyPort,
                onValueChange = { input ->
                    onUpdate(draft.copy(proxyPort = input.filter(Char::isDigit).take(5)))
                },
                modifier = Modifier.weight(1f),
                label = stringResource(Res.string.network_port),
                placeholder = "7890",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
    }
}

@Composable
private fun ProbeDiagnosticsCard(
    draft: NetworkForm,
    testing: Boolean,
    results: List<NetworkProbeResult>?,
    onTest: () -> Unit,
) {
    val resultByTarget = results?.associateBy { it.target }.orEmpty()
    val mirrorHost = draft.imageHost.trim()
    val haptic = rememberHapticCue()
    val testInteraction = remember { MutableInteractionSource() }
    val motion = MaterialTheme.motionScheme

    Column(
        modifier = Modifier
            .animateContentSize(motion.fastSpatialSpec())
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = stringResource(Res.string.network_test_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onTest()
                },
                enabled = !testing,
                interactionSource = testInteraction,
                shape = AppShapes.pill,
                contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.xs),
                modifier = Modifier.pressScale(testInteraction),
            ) {
                if (testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(Spacing.xs))
                    Text(stringResource(Res.string.network_testing))
                } else {
                    Text(stringResource(Res.string.network_test))
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            ProbeTargetRow(
                label = stringResource(Res.string.network_api),
                hostHint = null,
                testing = testing,
                result = resultByTarget[NetworkProbeTarget.API],
            )
            ProbeTargetRow(
                label = stringResource(Res.string.network_oauth),
                hostHint = null,
                testing = testing,
                result = resultByTarget[NetworkProbeTarget.OAUTH],
            )
            ProbeTargetRow(
                label = stringResource(Res.string.network_image),
                hostHint = mirrorHost.takeIf { it.isNotEmpty() },
                testing = testing,
                result = resultByTarget[NetworkProbeTarget.IMAGE],
            )
        }

        AnimatedVisibility(
            visible = results != null && !testing,
            enter = expandVertically(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            results?.let { ProbeAdviceBox(draft = draft, results = it) }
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
            result.passed -> Icon(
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
            if (result != null && !testing) {
                val route = buildList {
                    if (hostHint != null) add(stringResource(Res.string.network_probe_mirror))
                    add(result.protocol ?: stringResource(Res.string.network_probe_unknown))
                    result.statusCode?.let { add("HTTP $it") }
                }
                Text(route.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = neutralColor)
            }
        }

        val (statusText, statusColor) = when {
            testing -> stringResource(Res.string.network_testing) to neutralColor
            result == null -> stringResource(Res.string.network_probe_idle) to neutralColor
            result.isRejectedByServer -> stringResource(Res.string.network_probe_rejected, result.latencyMs) to warnColor
            result.passed && result.contentValid == null ->
                stringResource(Res.string.network_probe_replied, result.latencyMs) to neutralColor
            result.passed -> stringResource(Res.string.network_probe_ok, result.latencyMs) to successColor
            result.contentValid == false -> stringResource(Res.string.network_probe_invalid) to errorColor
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
    draft: NetworkForm,
    results: List<NetworkProbeResult>,
) {
    val allOk = results.all { it.passed }
    val anyRejected = results.any { it.isRejectedByServer }
    val anyRefused = results.any { it.error == NetworkProbeError.CONNECTION_REFUSED }
    val anyReset = results.any { it.error == NetworkProbeError.CONNECTION_RESET }
    val apiOk = results.any { it.target == NetworkProbeTarget.API && it.passed }
    val imageFailed = results.any { it.target == NetworkProbeTarget.IMAGE && !it.passed }

    val (messageRes, toneColor) = when {
        allOk -> Res.string.network_advice_all_ok to MaterialTheme.extendedColors.success
        anyRejected -> Res.string.network_advice_rejected to MaterialTheme.extendedColors.accentAmber
        anyRefused && draft.usesExplicitProxy -> Res.string.network_advice_proxy_refused to MaterialTheme.colorScheme.error
        apiOk && imageFailed -> Res.string.network_advice_image_only_failed to MaterialTheme.extendedColors.accentAmber
        anyReset && !draft.usesExplicitProxy -> Res.string.network_advice_reset to MaterialTheme.colorScheme.error
        else -> Res.string.network_advice_failed to MaterialTheme.colorScheme.error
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

private fun probeErrorLabelRes(error: NetworkProbeError?): UiStringId = when (error) {
    NetworkProbeError.TIMEOUT -> Res.string.network_err_timeout
    NetworkProbeError.CONNECTION_RESET -> Res.string.network_err_reset
    NetworkProbeError.CONNECTION_REFUSED -> Res.string.network_err_refused
    NetworkProbeError.DNS_FAILED -> Res.string.network_err_dns
    NetworkProbeError.TLS_FAILED -> Res.string.network_err_tls
    NetworkProbeError.NETWORK_ERROR, null -> Res.string.network_err_generic
}
