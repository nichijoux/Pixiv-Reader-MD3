package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
import com.pixiv.reader.feature.novel.state.NovelSeriesViewModel

/**
 * 系列详情共享主体（全屏路由 / 右栏 pane 共用）：内容槽位 + 下载弹窗 + 消息宿主（底部居中、避让导航栏）。
 * 弹窗可见性由调用方持有（全屏页 rememberSaveable / pane remember），经 [onShowDownloadDialogChange] 上抛修改。
 */
@Composable
internal fun NovelSeriesBody(
    viewModel: NovelSeriesViewModel,
    showDownloadDialog: Boolean,
    onShowDownloadDialogChange: (Boolean) -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        content()
        if (showDownloadDialog) {
            val target by viewModel.target.collectAsStateWithLifecycle()
            val exports by viewModel.exportState.collectAsStateWithLifecycle()
            DownloadSheet(
                exports = exports.forSelection(null, target),
                directory = viewModel.directory,
                isSeriesPage = true,
                hasSeries = true,
                onFormat = { format, selected ->
                    if (selected != null) viewModel.export(format, selected)
                    onShowDownloadDialogChange(false)
                },
                onDismiss = { onShowDownloadDialogChange(false) },
            )
        }
        NotificationHost(
            state = notificationHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }
}

/**
 * 系列详情内容区：三态 + LazyColumn（信息头 / 分册区 / 触底加载 / 底部沉浸式收尾）。
 * 分册卡点系列标题经 [onOpenSeries] 上抛（全屏页回当前系列，pane 经宿主原地切换）。
 */
@Composable
internal fun NovelSeriesList(
    viewModel: NovelSeriesViewModel,
    onOpenNovel: (Long) -> Unit,
    onOpenCover: (String) -> Unit,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onDownloadClick: () -> Unit,
) {
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val firstNovelCover by viewModel.firstNovelCover.collectAsStateWithLifecycle()
    val pagedState = viewModel.paged.collectAsPagedUiState()
    val items = pagedState.items
    // 开关状态机：单流收集后派生展示态 / 进行中
    val authorFollowState by viewModel.authorFollowState.collectAsStateWithLifecycle()
    val watchlistState by viewModel.watchlistState.collectAsStateWithLifecycle()
    val target by viewModel.target.collectAsStateWithLifecycle()
    val exports by viewModel.exportState.collectAsStateWithLifecycle()
    NovelSeriesListLayout(
        exportStatus = exports.forSelection(null, target).summary(),
        items = items,
        key = { it.id },
        isLoading = pagedState.isLoading,
        isLoadingMore = pagedState.isLoadingMore,
        hasMore = pagedState.hasMore,
        error = pagedState.error,
        onRetry = viewModel::load,
        onLoadMore = viewModel::loadMore,
        isWatchlisted = watchlistState.isOn,
        isWatchlisting = watchlistState.inFlight,
        onToggleWatchlist = viewModel::toggleWatchlist,
        downloading = items.isEmpty() && pagedState.isLoading,
        onDownload = onDownloadClick,
        header = detail?.let { info ->
            @Composable {
                SeriesHeader(
                    detail = info,
                    onOpenAuthor = onOpenUser,
                    coverUrl = firstNovelCover,
                    onOpenCover = { firstNovelCover?.let(onOpenCover) },
                    isAuthorFollowed = authorFollowState.isOn,
                    isAuthorFollowing = authorFollowState.inFlight,
                    onToggleFollowAuthor = viewModel::toggleFollowAuthor,
                )
            }
        },
    ) { novel, modifier ->
        NovelCard(
            novel = novel.toCardData(),
            onClick = { onOpenNovel(novel.id) },
            onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
            onToggleFavorite = { fav -> viewModel.toggleNovelFavorite(novel.id, fav) },
            onTagClick = onSearchTag,
            // 全屏页回当前系列（popUpTo 语义由导航处理），pane 经宿主原地切换
            onSeriesClick = { novel.series?.id?.let(onOpenSeries) },
            modifier = modifier,
        )
    }
}
