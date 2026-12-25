package com.pixiv.reader.feature.follow.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.ui.MixedWorkDetailPane
import com.pixiv.reader.core.comment.ui.NovelPaneSlot
import com.pixiv.reader.core.comment.ui.SeriesPaneSlot
import com.pixiv.reader.core.ui.component.layout.ListDetailScaffold
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.component.list.RefreshHapticEffect
import com.pixiv.reader.feature.follow.R
import com.pixiv.reader.feature.follow.data.FollowFeedMerger
import com.pixiv.reader.feature.follow.data.FollowState
import com.pixiv.reader.feature.follow.data.FollowType
import com.pixiv.reader.feature.follow.state.FollowViewModel

/**
 * 手机/平板统一左右结构：左列用户侧栏固定，右列三段页签 + 详情 pane。
 * 小说/系列 pane 由 app 组合根经槽位注入。
 * 本页无 Scaffold/TopAppBar，pane 侧需自行 statusBarsPadding，才能与其它宿主「pane 从顶栏下方起步」对齐。
 */
@Composable
fun FollowRoute(
    reselectKey: Int = 0,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onSearchTag: (String) -> Unit = {},
    novelDetailPane: NovelPaneSlot,
    seriesDetailPane: SeriesPaneSlot,
    viewModel: FollowViewModel = hiltViewModel(),
) {
    val windowClass = currentWindowSizeClass()

    val pane = rememberWorkDetailState()

    val users by viewModel.users.collectAsStateWithLifecycle()
    val selectedUserId by viewModel.selectedUserId.collectAsStateWithLifecycle()
    val followRestrict by viewModel.followRestrict.collectAsStateWithLifecycle()
    val usersLoading by viewModel.usersPaged.isLoading.collectAsStateWithLifecycle()
    val usersError by viewModel.usersPaged.error.collectAsStateWithLifecycle()
    val usersMore by viewModel.usersPaged.hasMore.collectAsStateWithLifecycle()
    val timeline by viewModel.timeline.collectAsStateWithLifecycle()
    val snapshot = key(timeline) { timeline?.state?.collectAsStateWithLifecycle()?.value } ?: FollowState()
    RefreshHapticEffect(snapshot.refreshing)

    ListDetailScaffold(
        selected = pane.selected,
        onClose = pane::close,
        onBack = pane::back,
        // 预留瀑布流单列宽度，保证窄平板竖屏也可打开右栏。
        minListWidth = 240.dp,
        leading = {
            FollowUserColumn(
                users = remember(users) { users.mapNotNull { it.user }.distinctBy { it.id } },
                id = { it.id },
                name = { it.name.orEmpty() },
                avatar = { it.profile_image_urls?.best() },
                selectedUserId = selectedUserId,
                followRestrict = followRestrict,
                isLoadingUsers = usersLoading,
                windowClass = windowClass,
                onSelectUser = { pane.close(); viewModel.selectUser(it) },
                onToggleFollowRestrict = { pane.close(); viewModel.toggleFollowRestrict() },
                hasMore = usersMore,
                retryLabel = if (usersError == null) null else stringResource(com.pixiv.reader.core.ui.R.string.retry),
                onLoadMoreUsers = viewModel::loadMoreUsers,
            )
        },
        listContent = { detailPaneEnabled ->
            val pager = rememberPagerState { FollowType.entries.size }
            FollowPages(
                state = pager,
                isRefreshing = snapshot.refreshing,
                onRefresh = { viewModel.request(FollowType.ALL, refresh = true) },
            ) { type, current ->
                FollowFeed(
                    items = remember(snapshot.items, type, selectedUserId) {
                        FollowFeedMerger.filter(snapshot.items, type, selectedUserId)
                    },
                    isLoading = !snapshot.loaded,
                    isLoadingMore = snapshot.busy && snapshot.loaded && !snapshot.refreshing,
                    hasMore = current && snapshot.hasMore(type),
                    hasError = snapshot.hasError(type),
                    windowClass = windowClass,
                    scrollToTopKey = reselectKey,
                    onSearchTag = onSearchTag,
                    onLoadMore = { viewModel.request(type) },
                    onRetry = { viewModel.request(type) },
                    onOpenIllust = { pane.open(it, WorkPaneKind.ILLUST, detailPaneEnabled, onOpenIllust) },
                    onOpenNovel = { pane.open(it, WorkPaneKind.NOVEL, detailPaneEnabled, onOpenNovel) },
                    onOpenUser = onOpenUser,
                    onOpenSeries = { pane.open(it, WorkPaneKind.SERIES, detailPaneEnabled, onOpenSeries) },
                    onToggleIllustFavorite = viewModel::toggleIllustFavorite,
                    onToggleNovelFavorite = viewModel::toggleNovelFavorite,
                )
            }
        },
        detailPane = {
            Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                MixedWorkDetailPane(
                    pane, stringResource(R.string.follow_detail_placeholder), onOpenUser, onOpenViewer,
                    onSearchTag, novelDetailPane, seriesDetailPane,
                )
            }
        },
    )
}
