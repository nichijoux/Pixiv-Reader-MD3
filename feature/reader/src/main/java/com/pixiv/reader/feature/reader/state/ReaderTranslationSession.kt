package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.network.translate.TranslationProvider
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.feature.reader.data.ReaderTranslationSegment
import com.pixiv.reader.feature.reader.data.readerTranslationSegments
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal data class ReaderTranslationState(
    val provider: TranslationProvider,
    val targetLang: String,
    val endpointHost: String?,
    val revision: Long,
    val enabled: Boolean = false,
    val index: Int = 0,
    val count: Int = 0,
    val original: String = "",
    val translated: String? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
) {
    override fun toString() = "ReaderTranslationState(enabled=$enabled, index=$index, count=$count)"
}

private fun TranslationSettings.disclosure(revision: Long): ReaderTranslationState {
    val endpoint = when (providerEnum) {
        TranslationProvider.LIBRE_TRANSLATE -> libreEndpoint
        TranslationProvider.CUSTOM_LLM -> llmBaseUrl
        else -> null
    }
    return ReaderTranslationState(
        provider = providerEnum,
        targetLang = effectiveTargetLang(),
        endpointHost = endpoint?.trim()?.removeSuffix("#")?.toHttpUrlOrNull()?.host,
        revision = revision,
    )
}

// 仅由当前阅读器主线程驱动。面板有自己的段落游标，不改写正文、书签、页码或搜索偏移。
internal class ReaderTranslationSession(
    private val scope: CoroutineScope,
    private val settings: StateFlow<TranslationSettings>,
    private val currentDocument: () -> NovelDocument?,
    private val buildIndex: suspend (NovelDocument) -> List<ReaderTranslationSegment> = {
        withContext(Dispatchers.Default) { readerTranslationSegments(it) }
    },
    private val translate: suspend (String, TranslationSettings, String) -> String,
) {
    private var config = settings.value
    private val mutableState = MutableStateFlow(config.disclosure(0L))
    val state = mutableState.asStateFlow()
    private var document: NovelDocument? = null
    private var segments: List<ReaderTranslationSegment> = emptyList()
    private var sourceAnchor = 0
    private var sourceIndex = -1
    private var indexing: Job? = null
    private var request: Job? = null
    private val results = object : LinkedHashMap<Int, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, String>?) = size > 16
    }

    // 收到设置事件或真正发送前都要比对快照；不能只看服务名和语言，自定义端点也可能已变。
    fun refreshConsent(): Boolean {
        if (settings.value != config || config.effectiveTargetLang() != state.value.targetLang ||
            (document != null && currentDocument() !== document)
        ) {
            stop()
            return false
        }
        return true
    }

    fun start(revision: Long, offset: Int) {
        if (!refreshConsent() || state.value.revision != revision || state.value.enabled) return
        val source = currentDocument() ?: return
        document = source
        sourceAnchor = offset
        mutableState.value = state.value.copy(enabled = true, loading = true)
        indexing = scope.launch {
            val indexed = buildIndex(source)
            currentCoroutineContext().ensureActive()
            if (!refreshConsent()) return@launch
            segments = indexed
            if (segments.isEmpty()) {
                mutableState.value = state.value.copy(loading = false)
            } else {
                sourceIndex = sourceSegment()
                show(sourceIndex, follow = false)
            }
        }
    }

    fun stop() {
        indexing?.cancel()
        request?.cancel()
        indexing = null
        request = null
        document = null
        segments = emptyList()
        results.clear()
        sourceIndex = -1
        config = settings.value
        mutableState.value = config.disclosure(state.value.revision + 1)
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

    fun retry() {
        if (state.value.failed) show(state.value.index, follow = false)
    }

    private fun show(index: Int, follow: Boolean) {
        if (!refreshConsent()) return
        request?.cancel()
        val part = segments[index]
        val cached = results[index]
        val selected = state.value.copy(
            original = part.text, translated = cached, index = index, count = segments.size,
            loading = cached == null, failed = false,
        )
        mutableState.value = selected
        if (cached != null) return
        val approved = config
        request = scope.launch {
            if (follow) delay(450)
            if (!refreshConsent()) return@launch
            val result = try {
                translate(part.text, approved, selected.targetLang).takeIf { it.isNotBlank() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            currentCoroutineContext().ensureActive()
            if (!refreshConsent()) return@launch
            if (result != null) results[index] = result
            mutableState.value = selected.copy(translated = result, loading = false, failed = result == null)
        }
    }
}
