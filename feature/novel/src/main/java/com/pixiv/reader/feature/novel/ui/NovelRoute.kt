package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.api.model.Novel
import com.pixiv.api.model.WatchlistSeries
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import com.pixiv.reader.core.ui.component.list.FeedPage
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.common.model.toCardData
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.ui.component.card.toSeriesCardData
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
import com.pixiv.reader.feature.novel.R
import com.pixiv.reader.feature.novel.state.NovelFeedViewModel
import com.pixiv.reader.feature.novel.state.matchesLanguageFilter

/**
 * 小说 Tab：推荐 / 关注 / 追更 三段页签 + 推荐页排行榜入口 banner。
 * 三流各自独立 PagedState（数据驻留 VM），关注/追更首次进入才加载；初始页由「我的-浏览设置-小说默认页」决定。
 */
@Composable
fun NovelRoute(
    reselectKey: Int = 0,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenNovelRanking: () -> Unit,
    onOpenSeries: (Long) -> Unit,
    onOpenReader: (Long) -> Unit,
    onResumeLocal: (Long, String) -> Unit,
    onOpenDocument: (String) -> Unit,
    onOpenCover: (String) -> Unit,
    viewModel: NovelFeedViewModel = hiltViewModel(),
) {
    val recentReading by viewModel.recentReading.collectAsStateWithLifecycle()
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onOpenDocument(uri.toString())
    }
    val pane = rememberWorkDetailState()

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val language by viewModel.novelDefaultLanguage.collectAsStateWithLifecycle()
    val filter = LocalContentFilter.current
    val info by viewModel.watchlistInfos.collectAsStateWithLifecycle()
    fun <T> feed(channel: NovelChannel, page: PagedUiState<T>) =
        FeedPage(page, { viewModel.load(channel) }, { viewModel.loadMore(channel) }, channel in refreshing)

    NovelChannels<Novel, WatchlistSeries>(
        selected = pane.selected, onClose = pane::close, onBack = pane::back,
        messages = { NotificationHost(notificationHostState, Modifier.navigationBarsPadding()) },
        onOpenDocument = {
            openDocument.launch(arrayOf(
                "text/plain", "text/markdown", "text/x-markdown", "application/epub+zip", "application/octet-stream",
            ))
        },
        onOpenRanking = onOpenNovelRanking, reselect = reselectKey,
        readDefault = viewModel::loadDefaultTab, onSelect = viewModel::select,
        onRefresh = { viewModel.load(it, refresh = true) },
        novels = { tab, current -> feed(tab, viewModel.pagedFor(tab).collectAsPagedUiState(current)) },
        id = Novel::id, filterKey = filter to language,
        filter = if (filter.isActive || language != NovelLanguageFilter.ALL) ({ tab, book ->
            filter.accepts(book) && (tab != NovelChannel.RECOMMEND || book.matchesLanguageFilter(language))
        }) else null,
        watched = { feed(NovelChannel.WATCHLIST, viewModel.watchlist.collectAsPagedUiState(it)) },
        watchId = WatchlistSeries::id, watchStates = { viewModel.watchStates.collectAsStateWithLifecycle().value },
        series = { it.toSeriesCardData(info[it.id], stringResource(R.string.novel_watchlist_masked)) },
        characters = { formatCountForNovel(it) },
        onOpenSeries = { item, dual -> if (!item.isMasked) pane.open(item.id, WorkPaneKind.SERIES, dual, onOpenSeries) },
        onOpenAuthor = { it.user?.id?.let(onOpenUser) },
        card = { novel, dual ->
            NovelCard(
                novel = novel.toCardData(), onClick = { pane.open(novel.id, WorkPaneKind.NOVEL, dual, onOpenNovel) },
                onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
                onToggleFavorite = { viewModel.toggleNovelFavorite(novel.id, it) }, onTagClick = onSearchTag,
                onSeriesClick = { pane.open(it, WorkPaneKind.SERIES, dual, onOpenSeries) }, modifier = Modifier.fillMaxWidth(),
            )
        },
        recent = {
            ContinueReadingLayout(
                entries = remember(recentReading) {
                    recentReading.map { entry ->
                        ResumeCard(entry, entry.novelId, entry.sourceKey, entry.title, entry.coverUrl,
                            entry.percentage, entry.chapterOrder)
                    }
                },
                onOpenReader = { entry ->
                    if (entry.sourceKey.isEmpty()) onOpenReader(entry.novelId)
                    else onResumeLocal(entry.novelId, entry.sourceKey)
                },
                onRemoveEntry = viewModel::removeContinueReading,
                onClearAll = viewModel::clearContinueReading,
            )
        },
        detail = {
            // 同一 backstack entry 作用域
            val detailVm: NovelViewModel = hiltViewModel()
            val commentVm: CommentListViewModel = hiltViewModel()
            pane.Content { target ->
                if (target.isNovel) {
                    NovelDetailPane(
                        selectedId = target.id,
                        placeholder = stringResource(R.string.novel_ranking_preview_placeholder),
                        onOpenReader = onOpenReader,
                        onOpenUser = onOpenUser,
                        onSearchTag = onSearchTag,
                        onOpenSeries = { pane.push(it, WorkPaneKind.SERIES) },
                        commentVm = commentVm,
                        viewModel = detailVm,
                    )
                } else {
                    NovelSeriesPane(
                        selectedId = target.id,
                        placeholder = stringResource(R.string.novel_series_pane_placeholder),
                        onOpenNovel = { pane.push(it, WorkPaneKind.NOVEL) },
                        onOpenSeries = { pane.push(it, WorkPaneKind.SERIES) },
                        onOpenUser = onOpenUser,
                        onOpenCover = onOpenCover,
                        onSearchTag = onSearchTag,
                        viewModel = hiltViewModel(),
                    )
                }
            }
        },
    )
}
