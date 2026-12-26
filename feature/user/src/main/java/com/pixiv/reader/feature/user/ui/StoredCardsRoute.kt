package com.pixiv.reader.feature.user.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.model.StoredPayload
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.feature.user.data.USER_PAYLOAD_GSON
import com.pixiv.reader.core.ui.component.card.CreatorProfile
import com.pixiv.reader.core.ui.component.card.CreatorProfileCard
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.restoreIllust
import com.pixiv.reader.feature.user.data.restoreNovelCardData
import com.pixiv.reader.feature.user.state.HistoryFilter
import com.pixiv.reader.feature.user.state.StoredCardsViewModel

@Composable
fun StoredCardsRoute(
    later: Boolean,
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: ((Long) -> Unit)? = null,
    detailPane: @Composable (WorkDetailTarget) -> Unit,
    viewModel: StoredCardsViewModel = hiltViewModel(),
) {
    val items = if (later) viewModel.later else viewModel.history
    val detail = rememberWorkDetailState(later)
    val notifications = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notifications)

    StoredWorkLayout(
        items = items,
        pane = detail,
        selectedId = WorkDetailTarget::id,
        onBack = onBack,
        detail = detailPane,
    ) { filter, page, pane ->
        val rows by page.collectAsStateWithLifecycle()
        if (rows.isEmpty()) {
            StoredEmpty(filter.empty(later), later, filter == HistoryFilter.ILLUST)
            return@StoredWorkLayout
        }
        when (filter) {
            HistoryFilter.ILLUST -> ArtworkList(rows, later, viewModel, onOpenUser) {
                detail.open(it, WorkPaneKind.ILLUST, pane, onOpenIllust)
            }
            HistoryFilter.NOVEL -> NovelList(rows, later, viewModel, onOpenUser, onOpenSeries) {
                detail.open(it, WorkPaneKind.NOVEL, pane, onOpenNovel)
            }
            HistoryFilter.USER -> UserHistoryList(rows, viewModel, onOpenUser)
        }
    }
}

@Composable
private fun ArtworkList(
    entries: List<StoredPayload>,
    later: Boolean,
    viewModel: StoredCardsViewModel,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
) {
    val illusts = remember(entries, later) {
        entries.map { entry ->
            if (later) restoreIllust(entry.json, USER_PAYLOAD_GSON, entry.id, entry.title, entry.cover)
            else restoreIllust(entry.json, entry.id, entry.title, entry.cover, includeAccountState = false)
        }.distinctBy { it.id }
    }
    IllustWaterfallGrid(
        illusts = illusts,
        onItemClick = onOpenIllust,
        onLoadMore = {},
        hasMore = false,
        isLoadingMore = false,
        onToggleFavorite = { id, fav -> viewModel.toggleIllustFavorite(id, fav) },
        onBookmarkUnknown = { id -> viewModel.bookmarkFromUnknown("illust", id) },
        onOpenUser = onOpenUser,
    )
}

@Composable
private fun NovelList(
    entries: List<StoredPayload>,
    later: Boolean,
    viewModel: StoredCardsViewModel,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: ((Long) -> Unit)?,
    onOpenNovel: (Long) -> Unit,
) {
    val untitled = stringResource(R.string.untitled)
    UserCardLazyColumn(items = entries, key = { it.id }) { entry, itemModifier ->
        val card = remember(entry, untitled, later) {
            restoreNovelCardData(
                entry.json, fallbackId = entry.id, fallbackTitle = entry.title ?: untitled,
                fallbackCoverUrl = entry.cover, requireValidId = later, includeAccountState = false,
            )
        }
        NovelCard(
            novel = card,
            onClick = { onOpenNovel(entry.id) },
            onOpenAuthor = { card.authorId.takeIf { it != 0L }?.let(onOpenUser) },
            onToggleFavorite = { fav -> viewModel.toggleNovelFavorite(entry.id, fav) },
            onBookmarkUnknown = { viewModel.bookmarkFromUnknown("novel", entry.id) },
            onTagClick = {},
            onSeriesClick = { if (onOpenSeries != null) card.seriesId?.let(onOpenSeries) },
            modifier = itemModifier,
        )
    }
}

@Composable
private fun UserHistoryList(
    entries: List<StoredPayload>,
    viewModel: StoredCardsViewModel,
    onOpenUser: (Long) -> Unit,
) {
    val unknown = stringResource(R.string.unknown_user)
    UserCardLazyColumn(items = entries, key = { it.id }) { entry, itemModifier ->
        CreatorProfileCard(
            profile = CreatorProfile(id = entry.id, name = entry.title ?: unknown, avatarUrl = entry.cover),
            onToggleFollow = { followed -> viewModel.toggleFollowUser(entry.id, followed) },
            onClick = { onOpenUser(entry.id) },
            modifier = itemModifier,
        )
    }
}
