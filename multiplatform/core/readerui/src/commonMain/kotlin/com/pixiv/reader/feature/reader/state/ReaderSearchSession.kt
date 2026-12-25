package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.feature.reader.data.NovelTextSearch
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ReaderSearchState(
    val query: String = "",
    val pending: Boolean = false,
    val matches: List<Int> = emptyList(),
    val index: Int = -1,
) {
    val offset: Int? get() = matches.getOrNull(index)
}

class ReaderSearchSession(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val currentDocument: () -> NovelDocument?,
) {
    private val _state = MutableStateFlow(ReaderSearchState())
    val state = _state.asStateFlow()
    private var job: Job? = null

    fun close() {
        job?.cancel()
        job = null
        _state.value = ReaderSearchState()
    }

    fun search(query: String) {
        job?.cancel()
        val document = currentDocument()
        if (document == null || query.isBlank()) {
            _state.value = ReaderSearchState(query)
            return
        }
        _state.value = ReaderSearchState(query, pending = true)
        job = scope.launch {
            delay(150)
            if (currentDocument() !== document) {
                _state.value = ReaderSearchState()
                return@launch
            }
            val matches = withContext(dispatcher) {
                NovelTextSearch.search(document.fullText, query) { ensureActive() }
            }
            if (currentDocument() !== document) {
                _state.value = ReaderSearchState()
                return@launch
            }
            ensureActive()
            _state.value = ReaderSearchState(query, matches = matches, index = if (matches.isEmpty()) -1 else 0)
        }
    }

    fun move(delta: Int) {
        val current = _state.value
        val target = current.index + delta
        if (target in current.matches.indices) _state.value = current.copy(index = target)
    }
}
