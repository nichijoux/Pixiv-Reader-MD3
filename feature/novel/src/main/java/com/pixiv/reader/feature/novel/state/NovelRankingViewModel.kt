package com.pixiv.reader.feature.novel.state

import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.network.feed.rankingEntries
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.config.matchesNovel
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.RankingQuery
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.ranking.state.RankingPagedViewModel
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
) : RankingPagedViewModel<UserEntry>(
    modes = NOVEL_MODES,
    board = RankingBoard.NOVEL,
    keySelector = { it.work.id },
) {

    // 默认读取「我的 → 小说默认显示语言」；页内临时切换不覆盖全局偏好
    init {
        viewModelScope.launch { session.defaultLanguage(userPreferences.settings.first().novelLanguage) }
    }

    override suspend fun fetch(query: RankingQuery, cursor: String?) =
        pixivRepository.request { rankingEntries(query, cursor, ::UserEntry) }

    fun toggleNovelFavorite(novelId: Long, nowFavorite: Boolean) =
        toggleFavoriteNotified(nowFavorite) { favoriteActions.toggleNovelFavorite(novelId, it) }
}

internal fun Novel.matchesLanguageFilter(filter: NovelLanguageFilter): Boolean =
    filter.matchesNovel(language, title, caption)
