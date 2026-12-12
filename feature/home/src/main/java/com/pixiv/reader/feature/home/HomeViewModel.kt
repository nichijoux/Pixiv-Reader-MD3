package com.pixiv.reader.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.reflect.TypeToken
import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.feed.FeedSnapshotStore
import com.pixiv.reader.core.network.paging.PagedState
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class HomeTab { RECOMMEND, FOLLOW }

/**
 * 推荐流 / 关注流 + 热门标签。冷启动先恢复上次快照（推荐/关注/标签），后台刷新成功后无感替换。
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
    private val snapshotStore: FeedSnapshotStore,
) : ViewModel() {

    val recommendPaged = PagedState<Illust>(keySelector = { it.id })
    val followingPaged = PagedState<Illust>(keySelector = { it.id })

    private val _trendingTags = MutableStateFlow<List<TrendingTag>>(emptyList())
    val trendingTags: StateFlow<List<TrendingTag>> = _trendingTags.asStateFlow()

    private val _tab = MutableStateFlow(HomeTab.RECOMMEND)
    val tab: StateFlow<HomeTab> = _tab.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val illustListType = object : TypeToken<List<Illust>>() {}.type
    private val tagListType = object : TypeToken<List<TrendingTag>>() {}.type

    /** 网络首载前要等它完成，否则旧快照晚到会与真实首页竞态。 */
    private val snapshotRestoreJob: Job

    init {
        snapshotRestoreJob = restoreSnapshots()
        loadTrendingTags()
        retry(HomeTab.RECOMMEND)
    }

    private fun restoreSnapshots(): Job = viewModelScope.launch {
        snapshotStore.restore<Illust>(FeedSnapshotStore.KEY_HOME_RECOMMEND, illustListType)
            ?.let { (items, nextUrl) -> recommendPaged.restoreSnapshot(items, nextUrl) }
        snapshotStore.restore<Illust>(FeedSnapshotStore.KEY_HOME_FOLLOW, illustListType)
            ?.let { (items, nextUrl) -> followingPaged.restoreSnapshot(items, nextUrl) }
        snapshotStore.restore<TrendingTag>(FeedSnapshotStore.KEY_HOME_TAGS, tagListType)
            ?.let { (tags, _) -> _trendingTags.value = tags }
    }

    fun selectTab(tab: HomeTab) {
        _tab.value = tab
        val page = pagedFor(tab)
        if (page.items.value.isEmpty() || page.isStale.value) retry(tab)
    }

    private fun pagedFor(tab: HomeTab) = when (tab) {
        HomeTab.RECOMMEND -> recommendPaged
        HomeTab.FOLLOW -> followingPaged
    }

    fun loadMore(targetTab: HomeTab = _tab.value) {
        viewModelScope.launch { pagedFor(targetTab).loadMore() }
    }

    fun retry(targetTab: HomeTab = _tab.value) {
        viewModelScope.launch {
            snapshotRestoreJob.join()
            pagedFor(targetTab).loadInitial({ fetchPage(targetTab) }, ::fetchNext)
        }
    }

    private suspend fun fetchPage(tab: HomeTab): Pageable<Illust> {
        val (key, page) = when (tab) {
            HomeTab.RECOMMEND -> FeedSnapshotStore.KEY_HOME_RECOMMEND to
                pixivRepository.api.getRecommendedIllusts(includeRanking = true)
            HomeTab.FOLLOW -> FeedSnapshotStore.KEY_HOME_FOLLOW to
                pixivRepository.api.getFollowingIllusts("all")
        }
        snapshotStore.save(key, page.items, illustListType, page.nextPageUrl)
        return page
    }

    private suspend fun fetchNext(url: String) = pixivRepository.api.getNextIllusts(url)

    fun pullRefresh(targetTab: HomeTab = _tab.value) {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                snapshotRestoreJob.join()
                pagedFor(targetTab).refreshPreserving({ fetchPage(targetTab) }, ::fetchNext)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    private fun loadTrendingTags() {
        viewModelScope.launch {
            runCatching { pixivRepository.api.getTrendingTags("illust") }
                .onSuccess { tags ->
                    val top = tags.trend_tags.take(10)
                    snapshotRestoreJob.join()
                    _trendingTags.value = top
                    snapshotStore.save(FeedSnapshotStore.KEY_HOME_TAGS, top, tagListType)
                }
        }
    }

    /** nowFavorite 是目标状态（组件回调传入）。 */
    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleIllustFavoriteSilent(viewModelScope, illustId, nowFavorite)
}
