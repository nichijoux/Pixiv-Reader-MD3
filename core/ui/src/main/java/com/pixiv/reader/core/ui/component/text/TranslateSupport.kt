package com.pixiv.reader.core.ui.component.text

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.translate.TextTranslator
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import kotlinx.coroutines.launch
import org.jsoup.Jsoup

/** 根部下发文本翻译器，详情页简介无需逐层透传回调。 */
val LocalTextTranslator = staticCompositionLocalOf<TextTranslator?> { null }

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
 * 作品简介一键翻译条：点击后在原简介下方原地展开译文，再次点击隐藏；
 * 网络不可达时提供「浏览器翻译」兜底入口。
 */
@Composable
fun CaptionTranslateBlock(
    rawHtml: String,
    modifier: Modifier = Modifier,
) {
    val translator = LocalTextTranslator.current ?: return
    val plainText = remember(rawHtml) { extractPlainTextFromCaptionHtml(rawHtml) }
    if (plainText.isBlank()) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var translated by remember(rawHtml) { mutableStateOf<String?>(null) }
    var visible by remember(rawHtml) { mutableStateOf(false) }
    var loading by remember(rawHtml) { mutableStateOf(false) }
    var failed by remember(rawHtml) { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(
                modifier = Modifier
                    .clip(AppShapes.pill)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable(enabled = !loading) {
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
                    }
                    .padding(horizontal = Spacing.smPlus, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 1.5.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Translate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = stringResource(
                        when {
                            loading -> R.string.translate_loading
                            visible && translated != null -> R.string.translate_hide
                            else -> R.string.translate_action
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (failed) {
                Text(
                    text = stringResource(R.string.translate_open_browser),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .clip(AppShapes.small)
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(TextTranslator.webTranslateUrl(plainText))),
                                )
                            }
                        }
                        .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
                )
            }
        }

        AnimatedVisibility(visible = visible && !translated.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.sm)
                    .clip(AppShapes.card)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.translate_result_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = translated.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
