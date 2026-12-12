package com.pixiv.reader.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.data.HomeFeed
import com.pixiv.reader.core.network.paging.PagedState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

typealias HomeTab = HomeFeed

/**
 * 推荐流 / 关注流 + 热门标签。冷启动先恢复上次快照（推荐/关注/标签），后台刷新成功后无感替换。
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val feeds: FeedRepository,
    private val favoriteActions: FavoriteActions,
) : ViewModel() {

    val recommendPaged = PagedState<Illust>(keySelector = { it.id })
    val followingPaged = PagedState<Illust>(keySelector = { it.id })

    private val _trendingTags = MutableStateFlow<List<TrendingTag>>(emptyList())
    val trendingTags: StateFlow<List<TrendingTag>> = _trendingTags.asStateFlow()

    private val _tab = MutableStateFlow(HomeTab.RECOMMEND)
    val tab: StateFlow<HomeTab> = _tab.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    /** 网络首载前要等它完成，否则旧快照晚到会与真实首页竞态。 */
    private val snapshotRestoreJob: Job

    init {
        snapshotRestoreJob = restoreSnapshots()
        loadTrendingTags()
        retry(HomeTab.RECOMMEND)
    }

    private fun restoreSnapshots(): Job = viewModelScope.launch {
        feeds.restoreHome(HomeTab.RECOMMEND)
            ?.let { (items, nextUrl) -> recommendPaged.restoreSnapshot(items, nextUrl) }
        feeds.restoreHome(HomeTab.FOLLOW)
            ?.let { (items, nextUrl) -> followingPaged.restoreSnapshot(items, nextUrl) }
        feeds.restoreTags()?.let { _trendingTags.value = it }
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
            pagedFor(targetTab).loadInitial({ feeds.home(targetTab) }, feeds::nextIllusts)
        }
    }

    fun pullRefresh(targetTab: HomeTab = _tab.value) {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                snapshotRestoreJob.join()
                pagedFor(targetTab).refreshPreserving({ feeds.home(targetTab) }, feeds::nextIllusts)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    private fun loadTrendingTags() {
        viewModelScope.launch {
            runCatching { feeds.trendingTags() }
                .onSuccess { tags ->
                    snapshotRestoreJob.join()
                    _trendingTags.value = tags
                }
        }
    }

    /** nowFavorite 是目标状态（组件回调传入）。 */
    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleIllustFavoriteSilent(viewModelScope, illustId, nowFavorite)
}
