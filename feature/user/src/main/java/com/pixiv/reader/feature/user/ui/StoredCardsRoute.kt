package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.shared.PageActions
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
    pages: PageActions,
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
        if (filter == HistoryFilter.ILLUST) {
            val illusts = remember(rows, later) {
                rows.map { row ->
                    if (later) restoreIllust(row.json, USER_PAYLOAD_GSON, row.id, row.title, row.cover)
                    else restoreIllust(row.json, row.id, row.title, row.cover, includeAccountState = false)
                }.distinctBy { it.id }
            }
            IllustWaterfallGrid(
                illusts, { detail.open(it, WorkPaneKind.ILLUST, pane, pages::openIllust) }, {}, false, false,
                onToggleFavorite = viewModel::toggleIllustFavorite, onOpenUser = pages::openUser,
                onBookmarkUnknown = { viewModel.bookmarkFromUnknown("illust", it) },
            )
            return@StoredWorkLayout
        }

        val untitled = stringResource(R.string.untitled)
        val unknown = stringResource(R.string.unknown_user)
        WorkFeed(PagedUiState(rows, false, false, false, null), StoredPayload::id, images = false) { entry, _, modifier ->
            if (filter == HistoryFilter.USER) {
                CreatorProfileCard(
                    profile = CreatorProfile(id = entry.id, name = entry.title ?: unknown, avatarUrl = entry.cover),
                    onToggleFollow = { viewModel.toggleFollowUser(entry.id, it) },
                    onClick = { pages.openUser(entry.id) }, modifier = modifier,
                )
            } else {
                val card = remember(entry, untitled, later) {
                    restoreNovelCardData(
                        entry.json, fallbackId = entry.id, fallbackTitle = entry.title ?: untitled,
                        fallbackCoverUrl = entry.cover, requireValidId = later, includeAccountState = false,
                    )
                }
                NovelCard(
                    novel = card, onClick = { detail.open(entry.id, WorkPaneKind.NOVEL, pane, pages::openNovel) },
                    onOpenAuthor = { pages.openUser(card.authorId) }, onToggleFavorite = { viewModel.toggleNovelFavorite(entry.id, it) },
                    onBookmarkUnknown = { viewModel.bookmarkFromUnknown("novel", entry.id) }, onTagClick = {},
                    onSeriesClick = { if (!later) card.seriesId?.let(pages::openSeries) }, modifier = modifier,
                )
            }
        }
    }
}
