package com.pixiv.reader.feature.reader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.network.translate.TranslationProvider
import com.pixiv.reader.core.network.translate.TranslationTargetLanguage
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.reader.state.ReaderTranslationState
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

// 确认框不接收带有路径、查询参数或认证信息的地址。
internal fun displayTranslationHost(host: String?): String? = host?.takeIf {
    it.isNotBlank() && it.length <= 260 && it.all { ch -> ch.isLetterOrDigit() || ch in ".:-_[]" }
}

@Composable
fun ReaderTranslationConsent(
    state: ReaderTranslationState,
    local: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val provider = when (state.provider) {
        TranslationProvider.GOOGLE -> "Google"
        TranslationProvider.MICROSOFT -> "Microsoft"
        TranslationProvider.MYMEMORY -> "MyMemory"
        TranslationProvider.LIBRE_TRANSLATE -> "LibreTranslate"
        TranslationProvider.CUSTOM_LLM -> stringResource(Res.string.reader_translate_custom)
    }
    val service = displayTranslationHost(state.endpointHost)?.let { "$provider ($it)" } ?: provider
    val language = TranslationTargetLanguage.fromCode(state.targetLang).nativeLabel.ifBlank { state.targetLang }
    ConfirmDialog(
        title = stringResource(if (local) Res.string.reader_translate_local else Res.string.reader_translate_title),
        confirmText = stringResource(Res.string.reader_translate_start),
        variant = ConfirmDialogVariant.NEUTRAL,
        icon = Icons.Filled.Translate,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        reserveActionSpace = true,
        bodyContent = {
            Text(
                text = stringResource(Res.string.reader_translate_consent, service, language),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
    )
}

/**
 * 翻译层与正文是兄弟节点，切换对照/译文时不改变分页容器的尺寸和原文坐标。
 * 段内独立滚动，原文的滑动/翻页手势仍可从上方发起。
 */
@Composable
internal fun ReaderTranslationPanel(
    state: ReaderTranslationState,
    colors: ReaderThemeColors,
    fontSize: Float,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showOriginal by remember(state.revision) { mutableStateOf(true) }
    val buttonColors = ButtonDefaults.textButtonColors(contentColor = colors.text)
    Surface(
        modifier = modifier
            .navigationBarsPadding()
            .widthIn(max = MAX_CONTENT_WIDTH_DP.dp)
            .fillMaxWidth()
            .fillMaxHeight(0.44f)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        color = colors.topBar,
        contentColor = colors.text,
        border = BorderStroke(0.5.dp, colors.divider),
        shape = AppShapes.large,
        shadowElevation = 4.dp,
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(enabled = state.index > 0, onClick = onPrevious) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(Res.string.reader_translate_previous))
                }
                Text(
                    text = if (state.count > 0) {
                        stringResource(Res.string.reader_translate_position, state.index + 1, state.count)
                    } else stringResource(Res.string.reader_translate_title),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge,
                )
                IconButton(enabled = state.index + 1 < state.count, onClick = onNext) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(Res.string.reader_translate_next))
                }
                TextButton(
                    onClick = { showOriginal = !showOriginal },
                    colors = buttonColors,
                    modifier = Modifier.weight(1.3f, fill = false).widthIn(max = 120.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (showOriginal) Res.string.reader_translate_only else Res.string.reader_translate_bilingual,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, stringResource(Res.string.reader_translate_close))
                }
            }
            HorizontalDivider(color = colors.divider)
            key(state.index, state.loading, showOriginal) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    val translated = state.translated
                    val label = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    val style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = fontSize.sp,
                        lineHeight = (fontSize * 1.55f).sp,
                    )
                    when {
                        state.loading -> {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.text, trackColor = colors.divider)
                            Text(stringResource(Res.string.reader_translate_loading), label, style = MaterialTheme.typography.bodyMedium)
                        }
                        state.failed -> {
                            Text(stringResource(Res.string.reader_translate_failed), label)
                            TextButton(onClick = onRetry, colors = buttonColors) { Text(stringResource(Res.string.retry)) }
                        }
                        translated != null -> Text(translated, label, style = style)
                        state.count == 0 -> Text(stringResource(Res.string.reader_translate_empty), label)
                    }
                    if (showOriginal && state.original.isNotBlank()) {
                        HorizontalDivider(color = colors.divider)
                        Text(state.original, color = colors.secondary, style = style)
                    }
                }
            }
        }
    }
}
