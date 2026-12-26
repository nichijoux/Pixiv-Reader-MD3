package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.core.ui.component.card.userCards
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ranking.ui.RankingPage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.novel.R
import com.pixiv.reader.feature.novel.state.NovelRankingViewModel

@Composable
fun NovelRankingRoute(
    pages: PageActions,
    viewModel: NovelRankingViewModel = hiltViewModel(),
) {
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)
    val date by viewModel.selectedDate.collectAsStateWithLifecycle()
    val filter = LocalFeedFilter.current.content
    val detailVm: NovelViewModel = hiltViewModel()
    val commentVm: CommentListViewModel = hiltViewModel()

    RankingPage(
        viewModel.session, rememberWorkDetailState(true, date), userCards(pages),
        favorite = viewModel::toggleFavorite,
        observe = { it.collectAsStateWithLifecycle().value }, filterKey = filter,
        contentFilter = if (filter.isActive) ({ filter.acceptsWork(it.work.adult, it.work.ai) }) else null,
        notifications = { NotificationHost(notificationHostState, modifier = it) },
        detail = { target ->
            NovelDetailPane(
                selectedId = target.id,
                placeholder = stringResource(R.string.novel_ranking_preview_placeholder),
                pages = pages,
                commentVm = commentVm,
                viewModel = detailVm,
            )
        },
    )
}
