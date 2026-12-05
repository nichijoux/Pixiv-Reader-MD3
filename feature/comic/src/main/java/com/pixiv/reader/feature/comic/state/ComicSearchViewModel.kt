package com.pixiv.reader.feature.comic.state

import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.ComicWork
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.network.comic.ComicRepository
import com.pixiv.reader.core.network.message.MessageViewModel
import com.pixiv.reader.core.network.paging.PagedState
import com.pixiv.reader.feature.comic.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
    val resultsPaged = PagedState<ComicWork>(keySelector = { it.id })

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** 当前生效关键词（新搜索进行中时防旧词触底续页）。 */
    private var activeKeyword: String? = null

    private var searchJob: Job? = null

    fun search(keyword: String) {
        val kw = keyword.trim()
        if (kw.isEmpty()) return
        if (kw == activeKeyword && resultsPaged.error.value == null && searchJob?.isActive != true) {
            return
        }
        load(kw)
    }

    fun retry() {
        val kw = activeKeyword ?: _query.value.trim()
        if (kw.isEmpty()) return
        load(kw)
    }

    private fun load(keyword: String) {
        searchJob?.cancel()
        activeKeyword = keyword
        _query.value = keyword
        searchJob = viewModelScope.launch {
            resultsPaged.loadComicSearch(keyword, ::searchWorks)
        }
    }

    fun loadMore() {
        viewModelScope.launch { resultsPaged.loadMore() }
    }

    private suspend fun searchWorks(keyword: String, page: Int): List<ComicWork> = try {
        comicRepository.api.searchWorks(keyword, page).data?.officialWorks.orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        trySendMessage(loadFailureMessage(e, R.string.comic_load_failed_reason, R.string.comic_load_failed))
        throw e
    }
}
