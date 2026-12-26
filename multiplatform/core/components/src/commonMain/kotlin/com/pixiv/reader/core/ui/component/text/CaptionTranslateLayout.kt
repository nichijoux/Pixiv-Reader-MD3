package com.pixiv.reader.core.ui.component.text

import com.pixiv.reader.core.network.translate.TranslationClient
import com.pixiv.reader.core.network.translate.TranslationSession
import com.pixiv.reader.core.network.translate.TranslationState
import com.pixiv.reader.core.network.translate.TranslationFailure
import com.pixiv.reader.core.network.translate.TranslationTargetLanguage
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Close
import org.jetbrains.compose.resources.StringResource
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.translate.TranslationProvider
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import kotlinx.coroutines.flow.StateFlow
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

/** 根部提供当前账号的翻译服务。简介与小说阅读器分别控制各自的授权时机。 */
class CaptionTranslation(
    val settings: StateFlow<TranslationSettings>,
    val language: (TranslationSettings) -> String,
    val translate: suspend (String, TranslationSettings, String) -> String,
    val endpointHost: (TranslationSettings) -> String? = { null },
    val current: () -> Boolean = { true },
    val openBrowser: (String, String) -> Unit,
) {
    constructor(client: TranslationClient, current: () -> Boolean, openLink: (String) -> Unit) : this(
        settings = client.settings,
        language = client::language,
        endpointHost = client::host,
        current = current,
        translate = { text, approved, language -> client.translate(text, language, approved) },
        openBrowser = { text, language -> if (current()) openLink(client.browserUrl(text, language)) },
    )
}

val LocalTextTranslator = staticCompositionLocalOf<CaptionTranslation?> { null }

@Composable
fun TranslationConsentDialog(
    state: TranslationState,
    title: String,
    message: StringResource,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val provider = translationEngineTag(state.provider, stringResource(Res.string.reader_translate_custom))
    val service = state.endpointHost?.let { "$provider ($it)" } ?: provider
    val language = TranslationTargetLanguage.fromCode(state.targetLang).nativeLabel.ifBlank { state.targetLang }
    ConfirmDialog(
        title = title,
        confirmText = stringResource(Res.string.reader_translate_start),
        variant = ConfirmDialogVariant.NEUTRAL,
        icon = Icons.Filled.Translate,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        reserveActionSpace = true,
        bodyContent = {
            Text(
                text = stringResource(message, service, language),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
    )
}

@Composable
fun translationFailureLabel(failure: TranslationFailure?): String = stringResource(
    when (failure) {
        TranslationFailure.SETTINGS -> Res.string.translate_bad_settings
        TranslationFailure.EMPTY -> Res.string.translate_empty_response
        else -> Res.string.reader_translate_failed
    }
)

/** 简介正下方的展开/收起开关描述，与翻译按钮共用同一行等规格操作栏。 */
data class CaptionExpandToggle(
    val expanded: Boolean,
    val expandLabel: String,
    val collapseLabel: String,
    val onToggle: () -> Unit,
)

@Composable
internal fun CaptionTranslateBlock(
    plainText: String,
    modifier: Modifier,
    expandToggle: CaptionExpandToggle?,
) {
    val translator = LocalTextTranslator.current
    val canTranslate = translator != null && plainText.isNotBlank()
    if (!canTranslate && expandToggle == null) return
    val scope = rememberCoroutineScope()
    val settings = translator?.settings?.collectAsState()?.value ?: TranslationSettings()
    val language = translator?.language?.invoke(settings)
    val session = remember(plainText, translator, settings, language) {
        translator?.takeIf { canTranslate }?.let { service ->
            TranslationSession(
                scope, service.settings, { plainText }, service.language, service.endpointHost,
                service.translate, current = service.current,
            )
        }
    }
    DisposableEffect(session) { onDispose { session?.stop() } }
    val state = key(session) { session?.state?.collectAsState()?.value }
    val translated = state?.translated
    var visible by remember(session) { mutableStateOf(true) }
    var browser by remember(session) { mutableStateOf(false) }
    if (state != null && session != null && translator != null && (state.confirming || browser)) {
        val external = browser
        TranslationConsentDialog(
            state = if (external) state.copy(provider = TranslationProvider.GOOGLE, endpointHost = null) else state,
            title = stringResource(if (external) Res.string.translate_open_browser else Res.string.translate_action),
            message = Res.string.translate_caption_consent,
            onConfirm = {
                if (external) {
                    val approved = browser && state == session.state.value && session.refreshConsent()
                    browser = false
                    if (approved) translator.openBrowser(plainText, state.targetLang)
                } else {
                    session.confirm(state.revision)?.let { session.show(it) }
                }
            },
            onDismiss = {
                if (external) browser = false else session.dismiss(state.revision)
            },
        )
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            if (expandToggle != null) {
                CaptionActionPill(
                    label = if (expandToggle.expanded) expandToggle.collapseLabel else expandToggle.expandLabel,
                    icon = if (expandToggle.expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = expandToggle.onToggle,
                )
            }
            if (expandToggle != null && canTranslate) {
                Spacer(Modifier.weight(1f))
            }
            if (session != null && state != null) {
                val loading = state.loading
                val active = visible && translated != null
                CaptionActionPill(
                    label = stringResource(
                        when {
                            loading -> Res.string.translate_loading
                            active -> Res.string.translate_hide
                            else -> Res.string.translate_action
                        },
                    ),
                    icon = Icons.Filled.Translate,
                    loading = loading,
                    containerColor = if (active) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (active) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    onClick = {
                        when {
                            loading -> session.stop()
                            translated != null -> visible = !visible
                            state.failed -> session.retry()
                            else -> session.requestConsent()
                        }
                    },
                )
            }
        }

        if (state?.failed == true) {
            Text(
                text = translationFailureLabel(state.failure),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = Spacing.xs),
            )
            Text(
                text = stringResource(Res.string.translate_open_browser),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(top = Spacing.xs)
                    .clip(AppShapes.small)
                    .clickable(role = Role.Button) { browser = true }
                    .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
            )
        }

        AnimatedVisibility(
            visible = visible && !translated.isNullOrBlank(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.smPlus)
                    .clip(AppShapes.card)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Text(
                        text = stringResource(Res.string.translate_result_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = translationEngineTag(settings.providerEnum, settings.llmModel.trim().ifEmpty { "LLM" }),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = translated.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun CaptionActionPill(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    loading: Boolean = false,
) {
    Row(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(AppShapes.pill)
            .background(containerColor)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 1.75.dp,
                color = contentColor,
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
        )
        if (loading) Icon(Icons.Filled.Close, stringResource(Res.string.common_cancel), Modifier.size(16.dp))
    }
}

private fun translationEngineTag(provider: TranslationProvider, model: String): String = when (provider) {
    TranslationProvider.GOOGLE -> "Google"
    TranslationProvider.MICROSOFT -> "Microsoft"
    TranslationProvider.MYMEMORY -> "MyMemory"
    TranslationProvider.LIBRE_TRANSLATE -> "LibreTranslate"
    TranslationProvider.CUSTOM_LLM -> model
}
