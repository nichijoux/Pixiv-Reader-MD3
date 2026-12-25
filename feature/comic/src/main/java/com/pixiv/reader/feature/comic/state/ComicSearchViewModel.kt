package com.pixiv.reader.feature.comic.state

import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.model.ComicTile
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.network.comic.ComicRepository
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.feature.comic.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** search/v2 无 next_url，以 page:N 游标携带下一页页号。 */
@HiltViewModel
class ComicSearchViewModel @Inject constructor(
    private val comicRepository: ComicRepository,
) : MessageViewModel() {

    /** 搜索结果分页（关键词变更时 reset 重建）。 */
    val resultsPaged = PagedState<ComicTile>(accepts = { it.id > 0L }, keySelector = ComicTile::id)

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private var searchJob: Job? = null

    fun search(keyword: String) {
        val term = comicSearchTerm(keyword, _query.value, searchJob?.isActive == true) ?: return
        load(term)
    }

    fun retry() {
        if (searchJob?.isActive == true || _query.value.isEmpty()) return
        if (resultsPaged.hasMore.value && resultsPaged.hasPage.value) loadMore() else load(_query.value)
    }

    private fun load(keyword: String) {
        searchJob?.cancel()
        _query.value = keyword
        searchJob = viewModelScope.launch {
            resultsPaged.loadComicSearch(keyword, ::searchWorks)
        }
    }

    fun loadMore() {
        if (searchJob?.isActive != true) searchJob = viewModelScope.launch { resultsPaged.loadMore() }
    }

    private suspend fun searchWorks(keyword: String, page: Int): List<ComicTile?> = try {
        comicRepository.find(keyword, page)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        trySendMessage(loadFailureMessage(e, R.string.comic_load_failed_reason, R.string.comic_load_failed))
        throw e
    }
}
