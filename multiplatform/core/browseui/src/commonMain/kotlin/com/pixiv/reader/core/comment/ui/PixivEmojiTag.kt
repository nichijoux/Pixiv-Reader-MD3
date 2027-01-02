package com.pixiv.reader.core.comment.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.pixiv.reader.core.comment.data.EMOTE_TAG_REGEX
import com.pixiv.reader.shared.design.ArtworkImage as PixivImage
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes

/**
 * pixiv 评论文本表情映射：`(name)` → emoji 数字 id，URL 为
 * `https://s.pximg.net/common/images/emoji/{id}.png`，数据对齐 pixiv 官方
 * （Pixiv-Shaft Emoji.java / pixiv-viewer-app stampList.json 一致）。渲染侧、输入框与发布面板共用。
 */
val PIXIV_EMOJI_IDS: Map<String, Int> = mapOf(
    "normal" to 101,
    "surprise" to 102,
    "serious" to 103,
    "heaven" to 104,
    "happy" to 105,
    "excited" to 106,
    "sing" to 107,
    "cry" to 108,
    "normal2" to 201,
    "shame2" to 202,
    "love2" to 203,
    "interesting2" to 204,
    "blush2" to 205,
    "fire2" to 206,
    "angry2" to 207,
    "shine2" to 208,
    "panic2" to 209,
    "normal3" to 301,
    "satisfaction3" to 302,
    "surprise3" to 303,
    "smile3" to 304,
    "shock3" to 305,
    "gaze3" to 306,
    "wink3" to 307,
    "happy3" to 308,
    "excited3" to 309,
    "love3" to 310,
    "normal4" to 401,
    "surprise4" to 402,
    "serious4" to 403,
    "love4" to 404,
    "shine4" to 405,
    "sweat4" to 406,
    "shame4" to 407,
    "sleep4" to 408,
    "heart" to 501,
    "teardrop" to 502,
    "star" to 503,
)

// 声明顺序就是发布面板的展示顺序。
val PIXIV_EMOJI_TAGS: List<String> = PIXIV_EMOJI_IDS.keys.toList()

fun pixivEmojiUrl(tag: String): String? =
    PIXIV_EMOJI_IDS[tag]?.let { id -> "https://s.pximg.net/common/images/emoji/$id.png" }

@Composable
fun PixivEmojiTagImage(
    tag: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = Sizes.s24,
) {
    val url = pixivEmojiUrl(tag) ?: return
    PixivImage(
        url = url,
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        contentScale = ContentScale.Fit,
    )
}

/** 发布面板表情选择项：显示图像而非文本标签，点击后由外部插 `($tag)` 到草稿。 */
@Composable
fun PixivEmojiTagChip(
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .clip(AppShapes.card)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .size(Sizes.s36),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        PixivEmojiTagImage(tag, tag)
    }
}

private val emojiPlaceholder = Placeholder(24.sp, 24.sp, PlaceholderVerticalAlign.TextCenter)

fun buildEmojiAnnotatedString(
    text: String,
    contentDescription: String? = null,
): Pair<AnnotatedString, Map<String, InlineTextContent>> {
    if ('(' !in text) return AnnotatedString(text) to emptyMap()
    val builder = AnnotatedString.Builder()
    val inlineContent = mutableMapOf<String, InlineTextContent>()
    var last = 0
    for (match in EMOTE_TAG_REGEX.findAll(text)) {
        val tag = match.groupValues[1]
        val id = PIXIV_EMOJI_IDS[tag] ?: continue
        builder.append(text, last, match.range.first)
        val key = "emoji_$id"
        builder.appendInlineContent(key, "◼")
        inlineContent.getOrPut(key) {
            InlineTextContent(emojiPlaceholder) { PixivEmojiTagImage(tag, contentDescription) }
        }
        last = match.range.last + 1
    }
    builder.append(text, last, text.length)
    return builder.toAnnotatedString() to inlineContent
}
