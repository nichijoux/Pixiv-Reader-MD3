package com.pixiv.reader.core.ui.component.text

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow

class CaptionLinks(
    val openIllust: (Long) -> Unit = {},
    val openNovel: (Long) -> Unit = {},
    val openUser: (Long) -> Unit = {},
)

// 同类链接可由当前右栏接管；跨类型的链接交回宿主已有的导航栈。
val LocalCaptionLinks = staticCompositionLocalOf { CaptionLinks() }

/**
 * 透传 [Text] 的截断/布局参数（[maxLines] / [overflow] / [onTextLayout]），调用方既有「展开/收起 + 溢出检测」
 * 逻辑无需改动；首行缩进等文字样式经 [style] 传入。
 */
@Composable
fun HtmlCaptionText(
    html: String,
    modifier: Modifier = Modifier,
    style: TextStyle,
    color: Color = Color.Unspecified,
    linkColor: Color = MaterialTheme.colorScheme.primary,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    onOpenIllust: (Long) -> Unit = LocalCaptionLinks.current.openIllust,
    onOpenNovel: (Long) -> Unit = LocalCaptionLinks.current.openNovel,
    onOpenUser: (Long) -> Unit = LocalCaptionLinks.current.openUser,
    onOpenUrl: ((String) -> Unit)? = null,
) {
    val annotated = rememberCaptionHtml(html, linkColor, onOpenIllust, onOpenNovel, onOpenUser, onOpenUrl)
    // Text 无 color 参数：非默认色时并入 style（链接 span 样式仍覆盖之）
    val effectiveStyle = if (color != Color.Unspecified) style.copy(color = color) else style
    Text(
        text = annotated,
        modifier = modifier,
        style = effectiveStyle,
        maxLines = maxLines,
        overflow = overflow,
        onTextLayout = onTextLayout,
    )
}

@Composable
internal fun rememberCaptionHtml(
    html: String,
    linkColor: Color,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenUrl: ((String) -> Unit)?,
): AnnotatedString {
    // AnnotatedString 经 remember 缓存并内嵌首帧的链接回调，经 rememberUpdatedState 间接读取才能分发到新闭包
    val currentOnOpenIllust = rememberUpdatedState(onOpenIllust)
    val currentOnOpenNovel = rememberUpdatedState(onOpenNovel)
    val currentOnOpenUser = rememberUpdatedState(onOpenUser)
    val uriHandler = LocalUriHandler.current
    val currentOnOpenUrl = rememberUpdatedState(onOpenUrl)
    // 链接标识类型与正则捕获一致（复数 illusts/novels/users）；id 非法时静默忽略
    val onLinkClick = remember {
        { link: String ->
            val targetId = link.substringAfter(':').toLongOrNull()
            if (targetId != null && targetId > 0) {
                when (link.substringBefore(':')) {
                    "illusts" -> currentOnOpenIllust.value(targetId)
                    "novels" -> currentOnOpenNovel.value(targetId)
                    "users" -> currentOnOpenUser.value(targetId)
                }
            }
        }
    }
    val handleUrlClick: (String) -> Unit = remember(uriHandler) {
        { url: String ->
            val custom = currentOnOpenUrl.value
            if (custom != null) {
                custom(url)
            } else {
                // 设备无可用浏览器或 URI 异常时静默吞掉，防止详情页崩溃
                runCatching { uriHandler.openUri(url) }
            }
        }
    }
    return remember(html, linkColor, handleUrlClick) {
        parseCaptionHtml(html, linkColor, onLinkClick, handleUrlClick)
    }
}
