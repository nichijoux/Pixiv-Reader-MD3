package com.pixiv.reader.feature.follow.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.detail.state.IllustViewModel
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.ui.component.layout.ListDetailScaffold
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
    novelDetailPane: @Composable (
        selectedId: Long?,
        novelViewModel: NovelViewModel,
        commentViewModel: CommentListViewModel,
        onOpenSeries: (Long) -> Unit,
    ) -> Unit,
    seriesDetailPane: @Composable (
        selectedId: Long?,
        onOpenNovel: (Long) -> Unit,
        onOpenSeries: (Long) -> Unit,
    ) -> Unit,
    viewModel: FollowViewModel = hiltViewModel(),
) {
    val windowClass = currentWindowSizeClass()

    // 平板 pane 选中态：小说 / 作品 / 系列卡三选一（互相排斥，关闭时全清）
    var selectedNovelId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedIllustId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedSeriesId by rememberSaveable { mutableStateOf<Long?>(null) }
    // pane 间互跳返回栈（"N:小说"/"S:系列"/"I:作品"）：每次互跳压栈当前选中，
    // 返回键逐级还原上一个 pane，栈空才关闭 pane（防互跳链被返回键一步清空）
    var paneHistory by rememberSaveable { mutableStateOf(listOf<String>()) }

    fun selectPane(novelId: Long? = null, illustId: Long? = null, seriesId: Long? = null) {
        // 所有入口都同时清除其余类型，防止旧详情遮住新目标。
        selectedNovelId = novelId
        selectedIllustId = illustId
        selectedSeriesId = seriesId
    }

    val closePane = {
        selectPane()
        paneHistory = emptyList()
    }
    // 互跳前压栈当前选中（调用方先 push 再切换目标）
    val pushPaneHistory = {
        val current = selectedNovelId?.let { "N:$it" }
            ?: selectedIllustId?.let { "I:$it" }
            ?: selectedSeriesId?.let { "S:$it" }
        if (current != null) paneHistory = paneHistory + current
    }
    // 返回键：栈非空还原上一个选中，栈空关闭
    val popPaneOrClose = {
        val last = paneHistory.lastOrNull()
        if (last == null) {
            closePane()
        } else {
            paneHistory = paneHistory.dropLast(1)
            val id = last.substringAfter(":").toLongOrNull()
            when (last.substringBefore(":")) {
                "N" -> selectPane(novelId = id)
                "S" -> selectPane(seriesId = id)
                "I" -> selectPane(illustId = id)
                else -> selectPane()
            }
        }
    }

    // backstack entry 级，与小说 / 作品 Tab 的 pane 同款模式
    val novelDetailVm: NovelViewModel = hiltViewModel()
    val illustDetailVm: IllustViewModel = hiltViewModel()
    val commentVm: CommentListViewModel = hiltViewModel()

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
        selected = selectedNovelId ?: selectedIllustId ?: selectedSeriesId,
        onClose = closePane,
        onBack = popPaneOrClose,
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
                onSelectUser = { closePane(); viewModel.selectUser(it) },
                onToggleFollowRestrict = { closePane(); viewModel.toggleFollowRestrict() },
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
                    // 列表点击开启新的右栏导航链，手机直接打开全屏详情。
                    onOpenIllust = { id ->
                        if (detailPaneEnabled) {
                            paneHistory = emptyList(); selectPane(illustId = id)
                        } else onOpenIllust(id)
                    },
                    onOpenNovel = { id ->
                        if (detailPaneEnabled) {
                            paneHistory = emptyList(); selectPane(novelId = id)
                        } else onOpenNovel(id)
                    },
                    onOpenUser = onOpenUser,
                    onOpenSeries = { id ->
                        if (detailPaneEnabled) {
                            paneHistory = emptyList(); selectPane(seriesId = id)
                        } else onOpenSeries(id)
                    },
                    onToggleIllustFavorite = viewModel::toggleIllustFavorite,
                    onToggleNovelFavorite = viewModel::toggleNovelFavorite,
                )
            }
        },
        detailPane = {
            // 退场滑出期间保留最后一次选中项，防止关闭瞬间内容消失变透明
            var lastNovelId by remember { mutableStateOf(selectedNovelId) }
            var lastSeriesId by remember { mutableStateOf(selectedSeriesId) }
            var lastIllustId by remember { mutableStateOf(selectedIllustId) }
            if (selectedNovelId != null || selectedSeriesId != null || selectedIllustId != null) {
                lastNovelId = selectedNovelId
                lastSeriesId = selectedSeriesId
                lastIllustId = selectedIllustId
            }
            // pane 侧在此统一避让顶部 inset，与其它宿主行为对齐（避免悬浮关闭钮顶入状态栏）
            Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                when {
                    lastNovelId != null -> novelDetailPane(
                        lastNovelId,
                        novelDetailVm,
                        commentVm,
                        { id ->
                            pushPaneHistory()
                            selectPane(seriesId = id)
                        },
                    )
                    lastSeriesId != null -> seriesDetailPane(
                        lastSeriesId,
                        { id ->
                            pushPaneHistory()
                            selectPane(novelId = id)
                        },
                        { id ->
                            pushPaneHistory()
                            selectPane(seriesId = id)
                        },
                    )
                    lastIllustId != null -> IllustDetailWithCommentsPane(
                        selectedId = lastIllustId,
                        placeholder = stringResource(R.string.follow_detail_placeholder),
                        onOpenUser = onOpenUser,
                        onOpenViewer = onOpenViewer,
                        detailVm = illustDetailVm,
                        commentVm = commentVm,
                    )
                }
            }
        },
    )
}
