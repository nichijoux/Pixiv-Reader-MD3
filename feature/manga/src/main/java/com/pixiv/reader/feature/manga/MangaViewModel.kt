package com.pixiv.reader.feature.manga

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.paging.PagedState
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class MangaContentType { MANGA, ILLUST, UGOIRA }

/**
 * 漫画 Tab ViewModel：漫画 / 插画 / 动图三流，各自独立 [PagedState]（切类型懒加载、数据驻留 VM）。
 * 动图流只能走搜索过滤（content_type=ugoira）：Pixiv 无动图推荐/排行接口。
 */
@HiltViewModel
class MangaViewModel @Inject constructor(
    private val pixivRepository: PixivRepository,
    val ugoiraLoader: UgoiraLoader,
    private val favoriteActions: FavoriteActions,
) : ViewModel() {

    private val recommendPaged = PagedState<Illust>(keySelector = { it.id })
    private val illustPaged = PagedState<Illust>(keySelector = { it.id })
    private val ugoiraPaged = PagedState<Illust>(keySelector = { it.id })

    // 默认选中插画；菜单展示顺序由 MangaRoute 的 MENU_ORDER 决定，与枚举声明顺序解耦
    private val _tab = MutableStateFlow(MangaContentType.ILLUST)
    val tab: StateFlow<MangaContentType> = _tab.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    init {
        viewModelScope.launch { loadInitial(MangaContentType.ILLUST) }
    }

    fun selectTab(tab: MangaContentType) {
        _tab.value = tab
        if (pagedFor(tab).items.value.isEmpty()) {
            viewModelScope.launch { loadInitial(tab) }
        }
    }

    fun loadMore() {
        val paged = pagedFor(_tab.value)
        viewModelScope.launch { paged.loadMore() }
    }

    fun retry() {
        val target = _tab.value
        viewModelScope.launch { loadInitial(target) }
    }

    internal fun pagedFor(type: MangaContentType): PagedState<Illust> = when (type) {
        MangaContentType.MANGA -> recommendPaged
        MangaContentType.ILLUST -> illustPaged
        MangaContentType.UGOIRA -> ugoiraPaged
    }

    private suspend fun loadInitial(type: MangaContentType, refresh: Boolean = false) {
        val fetch: suspend () -> Pageable<Illust> = {
            when (type) {
                MangaContentType.MANGA -> pixivRepository.api.getRecommendedManga()
                MangaContentType.ILLUST -> pixivRepository.api.getRecommendedIllusts(includeRanking = true)
                MangaContentType.UGOIRA -> pixivRepository.api.searchIllusts(
                    word = UGOIRA_TAG,
                    // 显式最新排序，避免服务端默认排序导致刷新重复旧序。
                    sort = "date_desc",
                    contentType = UGOIRA_CONTENT_TYPE,
                )
            }
        }
        pagedFor(type).loadFirstPage(
            refresh = refresh,
            fetch = fetch,
            fetchNext = { pixivRepository.api.getNextIllusts(it) },
        )
    }

    fun pullRefresh() {
        if (_isRefreshing.value) return
        val target = _tab.value
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                loadInitial(target, refresh = true)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    /** nowFavorite 是目标状态（组件回调传入），无需先读本地缓存。 */
    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleIllustFavoriteSilent(viewModelScope, illustId, nowFavorite)

    companion object {
        /** 无专门动图推荐接口，只能靠高频 tag 过滤出纯动图（避免空词搜索）。 */
        private const val UGOIRA_TAG = "動画"
        private const val UGOIRA_CONTENT_TYPE = "ugoira"
    }
}
