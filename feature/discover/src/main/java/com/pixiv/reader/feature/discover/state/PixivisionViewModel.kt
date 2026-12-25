package com.pixiv.reader.feature.discover.state

import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.model.ArticlePreview
import com.pixiv.reader.core.network.feed.articlePage
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class PixivisionViewModel @Inject constructor(
    private val pixivRepository: PixivRepository,
) : androidx.lifecycle.ViewModel() {

    val paged = PagedState<ArticlePreview>(keySelector = { it.id })

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            if (!paged.needsInitialLoad()) return@launch
            paged.loadInitial(
                fetch = { pixivRepository.api.articlePage() },
                fetchNext = { pixivRepository.api.articlePage(it) },
            )
        }
    }

    fun loadMore() {
        viewModelScope.launch { paged.loadMore() }
    }
}
