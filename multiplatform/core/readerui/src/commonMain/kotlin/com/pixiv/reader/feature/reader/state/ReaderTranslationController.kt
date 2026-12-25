package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.network.translate.TranslationSession
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.feature.reader.data.ReaderTranslationSegment
import com.pixiv.reader.feature.reader.data.readerTranslationSegments
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 仅由当前阅读器主线程驱动。面板有自己的段落游标，不改写正文、书签、页码或搜索偏移。
open class ReaderTranslationController(
    scope: CoroutineScope,
    settings: StateFlow<TranslationSettings>,
    currentDocument: () -> NovelDocument?,
    language: (TranslationSettings) -> String,
    endpointHost: (TranslationSettings) -> String?,
    private val buildIndex: suspend (NovelDocument) -> List<ReaderTranslationSegment> = {
        withContext(Dispatchers.Default) { readerTranslationSegments(it) }
    },
    translate: suspend (String, TranslationSettings, String) -> String,
) : TranslationSession<NovelDocument>(scope, settings, currentDocument, language, endpointHost, translate) {
    private var segments: List<ReaderTranslationSegment> = emptyList()
    private var sourceAnchor = 0
    private var sourceIndex = -1
    private var indexing: Job? = null

    fun start(revision: Long, offset: Int) {
        val source = confirm(revision) ?: return
        sourceAnchor = offset
        indexing = scope.launch {
            val indexed = buildIndex(source)
            currentCoroutineContext().ensureActive()
            if (!refreshConsent()) return@launch
            segments = indexed
            if (segments.isEmpty()) {
                show("", count = 0)
            } else {
                sourceIndex = sourceSegment()
                show(sourceIndex, follow = false)
            }
        }
    }

    override fun onStop() {
        indexing?.cancel()
        indexing = null
        segments = emptyList()
        sourceIndex = -1
    }

    fun follow(offset: Int) {
        if (!state.value.enabled) return
        sourceAnchor = offset
        if (segments.isEmpty()) return
        val next = sourceSegment()
        if (next == sourceIndex) return
        sourceIndex = next
        if (next != state.value.index) show(next, follow = true)
    }

    // 首个结束位置大于原文偏移的文本段；换行/插图空隙取后一段，文末取最后一段。
    private fun sourceSegment(): Int {
        var low = 0
        var high = segments.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (segments[mid].endChar <= sourceAnchor) low = mid + 1 else high = mid
        }
        return low.coerceAtMost(segments.lastIndex)
    }

    fun move(delta: Int) {
        val index = state.value.index + delta
        if (index in segments.indices) show(index, follow = false)
    }

    private fun show(index: Int, follow: Boolean) {
        show(segments[index].text, index, segments.size, delayMs = if (follow) 450 else 0)
    }
}
