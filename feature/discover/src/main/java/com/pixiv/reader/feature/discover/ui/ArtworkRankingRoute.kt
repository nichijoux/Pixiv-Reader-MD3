package com.pixiv.reader.feature.discover.ui

import com.pixiv.reader.core.ui.component.card.userCards
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ranking.ui.RankingPage
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.discover.state.ArtworkRankingViewModel
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.resources.Res
import com.pixiv.reader.shared.resources.manga_ranking_preview_placeholder
import com.pixiv.reader.shared.design.localizedString
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.ui.component.detail.defaultIllustDetailStrings
import com.pixiv.reader.feature.discover.R

@Composable
fun ArtworkRankingRoute(
    board: RankingBoard,
    pages: PageActions,
) {
    val viewModel = hiltViewModel<ArtworkRankingViewModel, ArtworkRankingViewModel.Factory>(
        creationCallback = { it.create(board) },
    )
    val host = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, host)
    val date by viewModel.selectedDate.collectAsStateWithLifecycle()
    val filter = LocalFeedFilter.current.content
    val regular = board == RankingBoard.ILLUST || board == RankingBoard.MANGA
    RankingPage(
        viewModel.session, rememberWorkDetailState(false, date), userCards(pages),
        height = 220.dp, favorite = viewModel::toggleFavorite,
        observe = { it.collectAsStateWithLifecycle().value }, filterKey = filter,
        contentFilter = if (filter.isActive) ({ filter.acceptsWork(it.work.adult, it.work.ai) }) else null,
        notifications = { NotificationHost(host, modifier = it) },
        detail = { target ->
            val strings = defaultIllustDetailStrings()
            IllustDetailWithCommentsPane(
                selectedId = target.id,
                placeholder = if (regular) localizedString(Res.string.manga_ranking_preview_placeholder)
                    else stringResource(R.string.ranking_preview_placeholder),
                pages = pages, onSearchTag = pages::searchIllustTag,
                strings = if (regular) strings else strings.copy(expand = stringResource(R.string.ranking_detail_expand)),
            )
        },
    )
}
