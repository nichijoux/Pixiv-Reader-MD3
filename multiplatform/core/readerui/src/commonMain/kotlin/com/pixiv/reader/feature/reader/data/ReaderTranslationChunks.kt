package com.pixiv.reader.feature.reader.data

import com.pixiv.reader.core.network.translate.TranslationException
import com.pixiv.reader.core.network.translate.TranslationFailure
import com.pixiv.reader.core.network.translate.translationFailure
import com.pixiv.reader.core.network.translate.TranslationProvider
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// 书签定位沿用原文的 UTF-16 结束偏移，不随译文长度变化。
class ReaderTranslationSegment(
    val endChar: Int,
    val text: String,
)

private const val SEGMENT_CHARS = 2_000
// MyMemory 的 q 参数最多 500 个 UTF-8 字节；同时避免触发旧翻译器内 420 字符的二次切割。
private const val MY_MEMORY_BYTES = 500
private const val MY_MEMORY_CHARS = 420

fun readerTranslationSegments(document: NovelDocument): List<ReaderTranslationSegment> = buildList {
    for (block in document.blocks) {
        val text = when (block) {
            is NovelBlock.Heading -> block.text
            is NovelBlock.Paragraph -> block.text
            is NovelBlock.Quote -> block.text
            else -> continue
        }
        if (text.isBlank()) continue
        var from = 0
        while (from < text.length) {
            val to = text.sliceEnd(from, myMemory = false)
            val part = text.substring(from, to)
            if (part.isNotBlank()) {
                add(ReaderTranslationSegment(block.startChar + to, part))
            }
            from = to
        }
    }
}

suspend fun translateReaderChunks(
    text: String,
    provider: TranslationProvider,
    translate: suspend (String) -> String,
): String = buildString {
    var from = 0
    while (from < text.length) {
        currentCoroutineContext().ensureActive()
        val to = text.sliceEnd(from, myMemory = provider == TranslationProvider.MYMEMORY)
        // 翻译器会 trim 输入与响应。主动保留分片两端的换行与缩进，拼接时不插入额外换行。
        var start = from
        var end = to
        while (start < to && text[start].isWhitespace()) start++
        while (end > start && text[end - 1].isWhitespace()) end--
        append(text, from, start)
        if (start < end) {
            val result = try {
                translate(text.substring(start, end))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                throw TranslationException(error.translationFailure())
            }
            currentCoroutineContext().ensureActive()
            if (result.isBlank()) throw TranslationException(TranslationFailure.EMPTY)
            append(result)
        }
        append(text, end, to)
        from = to
    }
}

// 尽量在后半段的句末/空格处切。无断句时按码点切，避免截断代理对。
private fun String.sliceEnd(from: Int, myMemory: Boolean): Int {
    val limit = if (myMemory) MY_MEMORY_CHARS else SEGMENT_CHARS
    if (!myMemory && length - from <= limit) return length
    var pos = from
    var bytes = 0
    var sentence = -1
    var space = -1
    while (pos < length) {
        val ch = this[pos]
        val pair = ch.isHighSurrogate() && getOrNull(pos + 1)?.isLowSurrogate() == true
        val next = pos + if (pair) 2 else 1
        if (next - from > limit) break
        if (myMemory) {
            bytes += when {
                pair -> 4
                ch.code <= 0x7f -> 1
                ch.code <= 0x7ff -> 2
                else -> 3
            }
            if (bytes > MY_MEMORY_BYTES) break
        }
        if (ch in "。！？!?；;.\n") sentence = next
        else if (ch.isWhitespace()) space = next
        pos = next
    }
    if (pos == length) return length
    val threshold = from + (pos - from) / 2
    return when {
        sentence > threshold -> sentence
        space > threshold -> space
        else -> pos
    }
}
