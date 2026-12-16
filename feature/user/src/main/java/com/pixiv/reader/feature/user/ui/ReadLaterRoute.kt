package com.pixiv.reader.feature.user.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.component.layout.TopBarClearButton
import com.pixiv.reader.core.ui.component.layout.WorkDetailOverlay
import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.USER_PAYLOAD_GSON
import com.pixiv.reader.feature.user.data.restoreIllust
import com.pixiv.reader.feature.user.data.restoreNovelCardData
import com.pixiv.reader.feature.user.state.ReadLaterViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadLaterRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    detailPane: @Composable (WorkDetailTarget) -> Unit,
    viewModel: ReadLaterViewModel = hiltViewModel(),
) {
    val readLaterTabs = listOf("illust", "novel")
    val pagerState = rememberPagerState(pageCount = { readLaterTabs.size })
    val activeType = readLaterTabs[pagerState.currentPage]
    val activePage = viewModel.itemsFor(activeType)
    val items by activePage.collectAsStateWithLifecycle()
    val detail = rememberStoredWorkDetailState(activePage, ReadLaterEntity::targetId)
    val context = LocalContext.current
    val notificationHostState = com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState()
    com.pixiv.reader.core.ui.component.feedback.UiMessageEffect(viewModel.message, notificationHostState)

    Scaffold(
        topBar = {
            BackTopAppBar(
                title = stringResource(R.string.read_later_title),
                onBack = detailPaneBackAction(detail.selected, onBack),
                actions = {
                    if (items.isNotEmpty()) {
                        TopBarClearButton(
                            text = stringResource(R.string.history_clear),
                            onClick = {
                                detail.close()
                                viewModel.clearByType(activeType)
                            },
                        )
                    }
                },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        WorkDetailOverlay(
            state = detail,
            onOpenIllust = onOpenIllust,
            onOpenNovel = onOpenNovel,
            detailPane = detailPane,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        ) { openIllust, openNovel ->
            Column(modifier = Modifier.fillMaxSize()) {
                SegmentedPager(
                    tabs = readLaterTabs,
                    state = pagerState,
                    onSelect = {},
                    tabLabel = { if (it == "illust") R.string.history_filter_illust else R.string.history_filter_novel },
                    pageContent = { page, type ->
                        val pageItems by viewModel.itemsFor(type).collectAsStateWithLifecycle()
                        when (page) {
                            0 -> ReadLaterIllustList(
                                entries = pageItems,
                                onOpenIllust = openIllust,
                                onOpenUser = onOpenUser,
                                onToggleFavorite = viewModel::toggleIllustFavorite,
                                onBookmarkUnknown = { id -> viewModel.bookmarkFromUnknown("illust", id) },
                            )
                            else -> ReadLaterNovelList(
                                entries = pageItems,
                                context = context,
                                onOpenNovel = openNovel,
                                onOpenUser = onOpenUser,
                                onToggleFavorite = viewModel::toggleNovelFavorite,
                                onBookmarkUnknown = { id -> viewModel.bookmarkFromUnknown("novel", id) },
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ReadLaterIllustList(
    entries: List<ReadLaterEntity>,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    onBookmarkUnknown: (Long) -> Unit,
) {
    val illusts = remember(entries) {
        entries.map { restoreIllust(it.payloadJson, USER_PAYLOAD_GSON, it.targetId, it.title, it.coverUrl) }
    }
    if (illusts.isEmpty()) {
        EmptyBox(
            text = stringResource(R.string.read_later_empty_illust_title),
            hint = stringResource(R.string.read_later_empty_hint),
            icon = Icons.Filled.Image,
            accent = SettingAccentOrange,
        )
        return
    }
    IllustWaterfallGrid(
        illusts = illusts,
        onItemClick = onOpenIllust,
        onLoadMore = {},
        hasMore = false,
        isLoadingMore = false,
        onToggleFavorite = onToggleFavorite,
        onBookmarkUnknown = onBookmarkUnknown,
        onOpenUser = onOpenUser,
    )
}

@Composable
private fun ReadLaterNovelList(
    entries: List<ReadLaterEntity>,
    context: Context,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    onBookmarkUnknown: (Long) -> Unit,
) {
    val cards = remember(entries, context) {
        entries.map { entry ->
            entry to restoreNovelCardData(
                entry.payloadJson,
                fallbackId = entry.targetId,
                fallbackTitle = entry.title ?: context.getString(R.string.untitled),
                fallbackCoverUrl = entry.coverUrl,
                requireValidId = true,
                includeAccountState = false,
            )
        }
    }
    if (entries.isEmpty()) {
        EmptyBox(
            text = stringResource(R.string.read_later_empty_novel_title),
            hint = stringResource(R.string.read_later_empty_hint),
            icon = Icons.AutoMirrored.Filled.MenuBook,
            accent = SettingAccentOrange,
        )
        return
    }
    UserCardLazyColumn(items = cards, key = { it.first.id }) { (entry, card), itemModifier ->
        NovelCard(
            novel = card,
            onClick = { onOpenNovel(entry.targetId) },
            onOpenAuthor = { card.authorId.takeIf { it != 0L }?.let(onOpenUser) },
            onToggleFavorite = { fav -> onToggleFavorite(entry.targetId, fav) },
            onBookmarkUnknown = { onBookmarkUnknown(entry.targetId) },
            onTagClick = {},
            modifier = itemModifier,
        )
    }
}
