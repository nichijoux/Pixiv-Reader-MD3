package com.pixiv.reader.feature.reader.data

import com.pixiv.reader.core.network.translate.TextTranslator
import com.pixiv.reader.core.network.translate.TranslationProvider
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// 范围始终是原文的 UTF-16 偏移 [startChar, endChar)，不能使用译文长度推算书签。
internal class ReaderTranslationSegment(
    val blockIndex: Int,
    val startChar: Int,
    val endChar: Int,
    val text: String,
)

private const val SEGMENT_CHARS = 2_000
// MyMemory 的 q 参数最多 500 个 UTF-8 字节；同时避免触发旧翻译器内 420 字符的二次切割。
private const val MY_MEMORY_BYTES = 500
private const val MY_MEMORY_CHARS = 420

internal fun readerTranslationSegments(document: NovelDocument): List<ReaderTranslationSegment> = buildList {
    document.blocks.forEachIndexed { index, block ->
        val text = when (block) {
            is NovelBlock.Heading -> block.text
            is NovelBlock.Paragraph -> block.text
            is NovelBlock.Quote -> block.text
            else -> return@forEachIndexed
        }
        if (text.isBlank()) return@forEachIndexed
        var from = 0
        while (from < text.length) {
            val to = text.sliceEnd(from, myMemory = false)
            val part = text.substring(from, to)
            if (part.isNotBlank()) {
                add(ReaderTranslationSegment(index, block.startChar + from, block.startChar + to, part))
            }
            from = to
        }
    }
}

/** 显式使用用户同意的配置快照；不让小说正文进入简介翻译的全局 LRU。 */
internal suspend fun translateReaderText(
    text: String,
    translator: TextTranslator,
    settings: TranslationSettings,
    targetLang: String = settings.effectiveTargetLang(),
): String = translateReaderChunks(text, settings.providerEnum) { chunk ->
    translator.translate(chunk, targetLang = targetLang, overrideSettings = settings).getOrThrow()
}

internal suspend fun translateReaderChunks(
    text: String,
    provider: TranslationProvider,
    translate: suspend (String) -> String,
): String = buildString {
    var from = 0
    while (from < text.length) {
        currentCoroutineContext().ensureActive()
        val to = text.sliceEnd(from, myMemory = provider == TranslationProvider.MYMEMORY)
        // TextTranslator 会 trim 输入与响应。主动保留分片两端的换行与缩进，拼接时不插入额外换行。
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
            } catch (_: Exception) {
                // 服务端报错可能回显原文、URL 或凭证，不能送到 UI 或日志。
                currentCoroutineContext().ensureActive()
                error("Translation failed")
            }
            currentCoroutineContext().ensureActive()
            check(result.isNotBlank()) { "Empty translation" }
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
        val cp = codePointAt(pos)
        val next = pos + Character.charCount(cp)
        if (next - from > limit) break
        if (myMemory) {
            bytes += when {
                cp <= 0x7f -> 1
                cp <= 0x7ff -> 2
                cp <= 0xffff -> 3
                else -> 4
            }
            if (bytes > MY_MEMORY_BYTES) break
        }
        val ch = this[pos]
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
