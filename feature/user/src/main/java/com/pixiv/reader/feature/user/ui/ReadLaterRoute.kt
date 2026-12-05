package com.pixiv.reader.feature.user.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.gson.Gson
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.component.layout.TopBarClearButton
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.R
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
    viewModel: ReadLaterViewModel = hiltViewModel(),
) {
    val readLaterTabs = listOf("illust", "novel")
    val pagerState = rememberPagerState(pageCount = { readLaterTabs.size })
    val items by viewModel.itemsFor(readLaterTabs[pagerState.currentPage]).collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showClearConfirm by remember { mutableStateOf(false) }
    val gson = remember { Gson() }

    Scaffold(
        topBar = {
            BackTopAppBar(
                title = stringResource(R.string.read_later_title),
                onBack = onBack,
                actions = {
                    if (items.isNotEmpty()) {
                        TopBarClearButton(
                            text = stringResource(R.string.history_clear),
                            onClick = { showClearConfirm = true },
                        )
                    }
                },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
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
                                gson = gson,
                                onOpenIllust = onOpenIllust,
                                onOpenUser = onOpenUser,
                            )
                            else -> ReadLaterNovelList(
                                entries = pageItems,
                                gson = gson,
                                context = context,
                                onOpenNovel = onOpenNovel,
                                onOpenUser = onOpenUser,
                            )
                        }
                    },
                )
            }
        }
    }

    if (showClearConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.read_later_clear_title),
            message = stringResource(R.string.read_later_clear_message),
            confirmText = stringResource(R.string.history_clear),
            onConfirm = {
                viewModel.clearAll()
                showClearConfirm = false
            },
            onDismiss = { showClearConfirm = false },
        )
    }
}

@Composable
private fun ReadLaterIllustList(
    entries: List<ReadLaterEntity>,
    gson: Gson,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
) {
    val illusts = remember(entries) { entries.map { restoreIllust(it.payloadJson, gson, it.targetId, it.title, it.coverUrl) } }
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
        onOpenUser = onOpenUser,
    )
}

@Composable
private fun ReadLaterNovelList(
    entries: List<ReadLaterEntity>,
    gson: Gson,
    context: Context,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
) {
    val cards = remember(entries, context, gson) {
        entries.map { entry ->
            entry to restoreNovelCardData(
                entry.payloadJson,
                gson,
                entry.targetId,
                entry.title ?: context.getString(R.string.untitled),
                entry.coverUrl,
                requireValidId = true,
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
    val motionScheme = MaterialTheme.motionScheme
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.lg,
            top = Spacing.lg,
            end = Spacing.lg,
            bottom = Spacing.lg + navBarBottom,
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        items(cards, key = { it.first.id }) { (entry, card) ->
            NovelCard(
                novel = card,
                onClick = { onOpenNovel(entry.targetId) },
                onOpenAuthor = { card.authorId.takeIf { it != 0L }?.let(onOpenUser) },
                onToggleFavorite = {},
                onTagClick = {},
                modifier = Modifier.animateItem(
                    fadeInSpec = motionScheme.fastEffectsSpec<Float>(),
                    placementSpec = motionScheme.fastSpatialSpec<IntOffset>(),
                ),
            )
        }
    }
}
