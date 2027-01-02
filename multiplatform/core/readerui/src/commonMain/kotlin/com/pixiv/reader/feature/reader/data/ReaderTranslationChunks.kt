package com.pixiv.reader.feature.reader.data

import com.pixiv.reader.core.network.translate.TranslationException
import com.pixiv.reader.core.network.translate.TranslationFailure
import com.pixiv.reader.core.network.translate.translationFailure
import com.pixiv.reader.core.network.translate.translationSliceEnd
import com.pixiv.reader.core.network.translate.TranslationProvider
import com.pixiv.reader.core.novel.model.NovelDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// 书签定位沿用原文的 UTF-16 结束偏移，不随译文长度变化。
class ReaderTranslationSegment(
    val endChar: Int,
    val text: String,
)

fun readerTranslationSegments(document: NovelDocument): List<ReaderTranslationSegment> = buildList {
    for (block in document.blocks) {
        val text = block.text ?: continue
        if (text.isBlank()) continue
        var from = 0
        while (from < text.length) {
            val to = text.translationSliceEnd(from, myMemory = false)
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
        val to = text.translationSliceEnd(from, myMemory = provider == TranslationProvider.MYMEMORY)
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
