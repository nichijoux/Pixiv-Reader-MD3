package com.pixiv.reader.core.ui.component.text

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.translate.TextTranslator
import com.pixiv.reader.core.network.translate.TranslationProvider
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import kotlinx.coroutines.launch
import org.jsoup.Jsoup

/** 根部下发文本翻译器，详情页简介无需逐层透传回调。 */
val LocalTextTranslator = staticCompositionLocalOf<TextTranslator?> { null }

/** 简介正下方的展开/收起开关描述，与翻译按钮共用同一行等规格操作栏。 */
data class CaptionExpandToggle(
    val expanded: Boolean,
    val expandLabel: String,
    val collapseLabel: String,
    val onToggle: () -> Unit,
)

/** 将 Pixiv 简介 HTML 转为保留换行的干净纯文本供翻译接口使用。 */
fun extractPlainTextFromCaptionHtml(html: String): String {
    if (html.isBlank()) return ""
    val normalized = html
        .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("""</p\s*>""", RegexOption.IGNORE_CASE), "\n")
    val doc = Jsoup.parseBodyFragment(normalized)
    doc.outputSettings().prettyPrint(false)
    return doc.text().replace(Regex("""\n{3,}"""), "\n\n").trim()
}

/**
 * 作品/小说简介附属操作栏（展开/收起 + 一键翻译）：
 * 将两者收拢到同一行并保持一致的胶囊尺寸、图标与字重，避免“展开占满宽度而翻译偏小另起一行”的视觉割裂；
 * 点击翻译在下方原地展开译文，失败时提供「浏览器翻译」兜底入口。
 */
@Composable
fun CaptionTranslateBlock(
    rawHtml: String,
    modifier: Modifier = Modifier,
    expandToggle: CaptionExpandToggle? = null,
) {
    val translator = LocalTextTranslator.current
    val translationSettings = translator?.settings?.collectAsState()?.value ?: TranslationSettings()
    val settingsKey = remember(translationSettings) {
        translationSettings.cacheKeyPrefix(translationSettings.effectiveTargetLang())
    }
    val plainText = remember(rawHtml) { extractPlainTextFromCaptionHtml(rawHtml) }
    val canTranslate = translator != null && plainText.isNotBlank()
    if (!canTranslate && expandToggle == null) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var translated by remember(rawHtml, settingsKey) { mutableStateOf<String?>(null) }
    var visible by remember(rawHtml, settingsKey) { mutableStateOf(false) }
    var loading by remember(rawHtml, settingsKey) { mutableStateOf(false) }
    var failed by remember(rawHtml, settingsKey) { mutableStateOf(false) }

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
            if (canTranslate) {
                val active = visible && translated != null
                CaptionActionPill(
                    label = stringResource(
                        when {
                            loading -> R.string.translate_loading
                            active -> R.string.translate_hide
                            else -> R.string.translate_action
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
                        if (translated != null) {
                            visible = !visible
                        } else {
                            loading = true
                            failed = false
                            scope.launch {
                                translator.translate(plainText)
                                    .onSuccess { result ->
                                        translated = result
                                        visible = true
                                    }
                                    .onFailure {
                                        failed = true
                                    }
                                loading = false
                            }
                        }
                    },
                )
            }
        }

        if (failed && canTranslate) {
            Text(
                text = stringResource(R.string.translate_open_browser),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .padding(top = Spacing.xs)
                    .clip(AppShapes.small)
                    .clickable(role = Role.Button) {
                        runCatching {
                            val targetLang = translationSettings.effectiveTargetLang()
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(TextTranslator.webTranslateUrl(plainText, targetLang)),
                                ),
                            )
                        }
                    }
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
                        text = stringResource(R.string.translate_result_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = translationEngineTag(translationSettings),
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
            .clickable(enabled = !loading, role = Role.Button, onClick = onClick)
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
    }
}

private fun translationEngineTag(settings: TranslationSettings): String = when (settings.providerEnum) {
    TranslationProvider.GOOGLE -> "Google"
    TranslationProvider.MICROSOFT -> "Bing"
    TranslationProvider.MYMEMORY -> "MyMemory"
    TranslationProvider.LIBRE_TRANSLATE -> "LibreTranslate"
    TranslationProvider.CUSTOM_LLM -> settings.llmModel.trim().ifEmpty { "LLM" }
}
