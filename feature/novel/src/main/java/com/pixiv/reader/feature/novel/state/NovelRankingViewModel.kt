package com.pixiv.reader.feature.novel.state

import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.config.matchesNovel
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.RankingQuery
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.feed.novelRanking
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.ranking.state.RankingPagedViewModel
import com.pixiv.reader.core.ui.state.PagedState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 6 段榜单；分段/惰性加载/重试/触底由 [RankingPagedViewModel] 承担，mode 与插画榜通用。 */
@HiltViewModel
class NovelRankingViewModel @Inject constructor(
    private val pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
    private val userPreferences: UserPreferences,
) : RankingPagedViewModel<Novel>(
    modes = NOVEL_MODES,
    board = RankingBoard.NOVEL,
    accepts = { it.id > 0L },
    keySelector = { it.id },
) {

    // 默认读取「我的 → 小说默认显示语言」；页内临时切换不覆盖全局偏好
    init {
        viewModelScope.launch { session.defaultLanguage(userPreferences.novelDefaultLanguage.first()) }
    }

    override suspend fun loadInitialFor(paged: PagedState<Novel>, query: RankingQuery) {
        paged.loadInitial(
            fetch = { pixivRepository.request { novelRanking(query) } },
            fetchNext = { pixivRepository.request { novelRanking(query, it) } },
        )
    }

    fun toggleNovelFavorite(novelId: Long, nowFavorite: Boolean) =
        toggleFavoriteNotified(
            nowFavorite,
            CoreR.string.core_msg_bookmarked,
            CoreR.string.core_msg_unbookmarked,
            CoreR.string.core_msg_action_failed,
        ) { favoriteActions.toggleNovelFavorite(novelId, it) }
}

internal fun Novel.matchesLanguageFilter(filter: NovelLanguageFilter): Boolean =
    filter.matchesNovel(language, title, caption)
