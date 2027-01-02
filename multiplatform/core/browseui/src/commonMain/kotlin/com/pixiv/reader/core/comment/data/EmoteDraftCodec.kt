package com.pixiv.reader.core.comment.data

/**
 * 评论草稿编解码：草稿文本（含 `(tag)` 文本表情与开头 `@昵称 ` 提及）↔ 段落序列。
 *
 * 输入框侧把 Emote/Mention 各渲染为 1 个 [EMOTE_SENTINEL] 占位字符 + Span，退格一次即整块删除；
 * 对外状态仍是纯文本草稿（发布 API 协议不变）。本文件为纯函数，本地 JVM 单测覆盖。
 */

/** 表情/提及在编辑缓冲区中的占位字符（不可见对象替换符）。 */
const val EMOTE_SENTINEL = '\uFFFC'

const val MENTION_TEXT_SCALE = 0.82f
private const val CHIP_MAX_NAME_LENGTH = 10

/** 仅显示时截断，草稿和提交内容保留完整昵称。 */
fun mentionLabel(name: String): String =
    if (name.length <= CHIP_MAX_NAME_LENGTH) name
    else name.take(CHIP_MAX_NAME_LENGTH).dropLastWhile { it.isHighSurrogate() } + "…"

sealed interface EmoteSegment {
    data class Text(val value: String) : EmoteSegment

    data class Emote(val tag: String) : EmoteSegment

    /** 序列化为 `@name `（含尾随空格） */
    data class Mention(val name: String) : EmoteSegment
}

internal val EMOTE_TAG_REGEX = Regex("""\(([a-z0-9_]+)\)""")

/**
 * 未命中 [knownTags] 的 `(word)` 保持原文本不转图；[mentionName] 必须精确匹配（不能用 `\S+` 截断，
 * pixiv 昵称可含空格）。
 */
fun encodeEmoteDraft(
    draft: String,
    knownTags: Set<String>,
    mentionName: String? = null,
): List<EmoteSegment> {
    if (draft.isEmpty()) return emptyList()
    if (mentionName.isNullOrEmpty() && '(' !in draft) return listOf(EmoteSegment.Text(draft))
    return draftSegments(draft) { append ->
        var start = 0
        if (!mentionName.isNullOrEmpty() && draft.startsWith("@$mentionName ")) {
            start = mentionName.length + 2
            append(0, start, EmoteSegment.Mention(mentionName))
        }
        for (match in EMOTE_TAG_REGEX.findAll(draft, start)) {
            val tag = match.groupValues[1]
            if (tag in knownTags) append(match.range.first, match.range.last + 1, EmoteSegment.Emote(tag))
        }
    }
}

/** 两种编辑器都按原始偏移切分普通文本。空片段表示输入法留下的孤立占位符。 */
fun draftSegments(
    source: CharSequence,
    scan: (append: (Int, Int, EmoteSegment?) -> Unit) -> Unit,
): List<EmoteSegment> = buildList {
    var start = 0
    fun plain(end: Int) {
        if (start < end) add(EmoteSegment.Text(source.substring(start, end)))
    }
    scan { from, until, segment ->
        plain(from)
        if (segment != null) add(segment)
        start = until
    }
    plain(source.length)
}

fun EmoteSegment.toDraftText(): String = when (this) {
    is EmoteSegment.Text -> value
    is EmoteSegment.Emote -> "($tag)"
    is EmoteSegment.Mention -> "@$name "
}

fun List<EmoteSegment>.toDraftText(): String = joinToString(separator = "") { it.toDraftText() }
