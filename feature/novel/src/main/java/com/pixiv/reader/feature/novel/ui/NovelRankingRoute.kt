package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ranking.ui.RankingPage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.novel.R
import com.pixiv.reader.feature.novel.state.NovelRankingViewModel
import com.pixiv.reader.feature.novel.state.matchesLanguageFilter

@Composable
fun NovelRankingRoute(
    onBack: () -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onOpenReader: (Long) -> Unit,
    viewModel: NovelRankingViewModel = hiltViewModel(),
) {
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)
    val date by viewModel.selectedDate.collectAsStateWithLifecycle()
    val filter = LocalContentFilter.current
    val detailVm: NovelViewModel = hiltViewModel()
    val commentVm: CommentListViewModel = hiltViewModel()

    RankingPage(
        viewModel.session, rememberWorkDetailState(true, date), onBack,
        preview = { WorkDetailTarget(it.id, WorkPaneKind.NOVEL) }, onOpen = { onOpenNovel(it.id) },
        observe = { it.collectAsStateWithLifecycle().value }, filterKey = filter,
        contentFilter = if (filter.isActive) filter::accepts else null,
        languageMatches = { language, item -> item.matchesLanguageFilter(language) },
        notifications = { NotificationHost(notificationHostState, modifier = it) },
        detail = { target ->
            NovelDetailPane(
                selectedId = target.id,
                placeholder = stringResource(R.string.novel_ranking_preview_placeholder),
                onOpenReader = onOpenReader,
                onOpenUser = onOpenUser,
                onOpenSeries = onOpenSeries,
                onSearchTag = onSearchTag,
                commentVm = commentVm,
                viewModel = detailVm,
            )
        },
    ) { item, rank, open, _ ->
        NovelCard(
            novel = item.toCardData(), rank = rank, onClick = open,
            onOpenAuthor = { item.user?.id?.let(onOpenUser) },
            onToggleFavorite = { viewModel.toggleNovelFavorite(item.id, it) },
            onTagClick = onSearchTag, onSeriesClick = onOpenSeries,
        )
    }
}
