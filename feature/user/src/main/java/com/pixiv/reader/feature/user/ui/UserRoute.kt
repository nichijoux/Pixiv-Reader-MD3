package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.PixivConstants
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.comment.ui.MixedWorkDetailPane
import com.pixiv.reader.core.comment.ui.NovelPaneSlot
import com.pixiv.reader.core.comment.ui.SeriesPaneSlot
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.layout.ListDetailScaffold
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.UserSection
import com.pixiv.reader.feature.user.state.UserViewModel
import kotlinx.coroutines.launch

/**
 * 平板 Master-Detail：作品卡复用 core:ui [IllustDetailPane]，小说/系列 pane 经槽位由 app 组合根注入
 * （feature 之间禁止依赖，故不直接引用）。右栏互跳逐级返回。
 * 头部折叠由 NestedScrollConnection 接管：上滑先收简介+统计行，列表到顶后下滑先展开。
 */
@Composable
fun UserRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onOpenCover: (String) -> Unit,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    // 空则复用 [onSearchTag]
    onNovelSearchTag: ((String) -> Unit)? = null,
    onOpenSeries: (Long) -> Unit,
    onOpenMangaSeries: (Long) -> Unit,
    onOpenUserBookmarks: () -> Unit,
    onOpenUserFollowing: () -> Unit,
    onOpenDownloads: () -> Unit = {},
    novelDetailPane: NovelPaneSlot,
    seriesDetailPane: SeriesPaneSlot,
    viewModel: UserViewModel = hiltViewModel(),
) {
    val user by viewModel.user.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val followState by viewModel.followState.collectAsStateWithLifecycle()
    val isFollowed = followState.isOn
    val isFollowing = followState.inFlight
    val blockState by viewModel.blockState.collectAsStateWithLifecycle()
    val isBlocked = blockState.isOn
    val canToggleBlock by viewModel.canToggleBlock.collectAsStateWithLifecycle()
    val isBlocking = blockState.inFlight || !canToggleBlock
    val isLocalBlocked by viewModel.isLocalBlocked.collectAsStateWithLifecycle()
    val seriesInfos by viewModel.seriesInfos.collectAsStateWithLifecycle()
    val activeBatch by viewModel.activeBatch.collectAsStateWithLifecycle()
    var showBatchSheet by rememberSaveable { mutableStateOf(false) }
    var showBlockConfirm by remember(user?.id, isBlocked) { mutableStateOf(false) }

    val pane = rememberWorkDetailState()
    val sections = UserSection.entries
    // Pager 状态外提：统计格点击直接滚分区，SegmentedPager 复用同一状态
    val pagerState = rememberPagerState(
        pageCount = { sections.size },
    )
    val scope = rememberCoroutineScope()

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    val confirmedZeroWorks = user?.hasNoWorks == true
    val openBatch = { showBatchSheet = true }
    val actions = userDetailActions(
        detailOpen = pane.selected != null,
        confirmedZeroWorks = confirmedZeroWorks,
        onOpenBookmarks = onOpenUserBookmarks,
        onOpenFollowing = onOpenUserFollowing,
        onDownload = openBatch,
    )
    ListDetailScaffold(
        selected = pane.selected,
        onClose = pane::close,
        onBack = pane::back,
        topBar = {
            UserPageTopBar(
                title = user?.name ?: stringResource(R.string.user_title_default),
                onBack = detailPaneBackAction(pane.selected, onBack),
                hasUser = user != null,
                isSelf = viewModel.isSelf,
                isLocalBlocked = isLocalBlocked,
                confirmedZeroWorks = confirmedZeroWorks,
                onToggleLocalBlock = viewModel::toggleLocalBlock,
                onDownload = openBatch.takeIf { actions.isEmpty() },
            )
        },
        snackbarHost = {
            // 沉浸式底部：Scaffold 已不垫内容，通知条需自行避开系统导航栏（不会双重避让）
            NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding())
        },
        listContent = { detailPaneEnabled ->
            when {
                isLoading && user == null -> UserProfileSkeleton()
                error != null && user == null -> error!!.let { msg ->
                    ErrorBox(message = stringResource(msg.res, *msg.args.toTypedArray()), onRetry = viewModel::load)
                }
                user == null -> EmptyBox(stringResource(R.string.user_not_found))
                else -> {
                    val detail = checkNotNull(user)
                    UserSectionLayout(
                        pagerState = pagerState,
                        actions = actions,
                        onSelect = viewModel::selectSection,
                        profile = {
                            UserProfileRow(
                                user = detail,
                                isSelf = viewModel.isSelf,
                                isFollowed = isFollowed,
                                isFollowing = isFollowing,
                                isBlocked = isBlocked,
                                isBlocking = isBlocking,
                                onToggleFollow = viewModel::toggleFollow,
                                onFollowPrivately = { viewModel.toggleFollow(PixivConstants.RESTRICT_PRIVATE) },
                                onToggleBlock = {
                                    if (isBlocked) viewModel.toggleBlock() else showBlockConfirm = true
                                },
                                onOpenAvatar = onOpenCover,
                            )
                        },
                        details = {
                            UserProfileDetails(
                                user = detail,
                                formatCount = { formatCount(it) },
                                onScrollToSection = { sec ->
                                    scope.launch { pagerState.animateScrollToPage(sections.indexOf(sec)) }
                                },
                                onOpenUserBookmarks = onOpenUserBookmarks,
                                onOpenUserFollowing = onOpenUserFollowing,
                            )
                        },
                    ) { tab, manga, active ->
                        val more = { if (active) viewModel.loadMore() }
                        when (tab) {
                            UserSection.ILLUST, UserSection.MANGA -> SectionIllust(
                                paged = if (tab == UserSection.ILLUST) viewModel.illustPaged else viewModel.mangaPaged,
                                onOpenIllust = { pane.open(it, WorkPaneKind.ILLUST, detailPaneEnabled, onOpenIllust) },
                                onOpenUser = onOpenUser,
                                onToggleFavorite = viewModel::toggleIllustFavorite,
                                onRetry = viewModel::retrySection,
                                onLoadMore = more,
                            )
                            UserSection.NOVEL -> SectionNovel(
                                paged = viewModel.novelPaged,
                                onOpenNovel = { pane.open(it, WorkPaneKind.NOVEL, detailPaneEnabled, onOpenNovel) },
                                onOpenUser = onOpenUser,
                                onOpenSeries = { pane.open(it, WorkPaneKind.SERIES, detailPaneEnabled, onOpenSeries) },
                                onToggleFavorite = { id, fav -> viewModel.toggleNovelFavorite(id, fav) },
                                onTagClick = onNovelSearchTag ?: onSearchTag,
                                onRetry = viewModel::retrySection,
                                onLoadMore = more,
                            )
                            UserSection.SERIES -> SectionSeries(
                                paged = viewModel.seriesPaged,
                                infos = seriesInfos,
                                mangaPaged = viewModel.mangaSeriesPaged,
                                onOpenSeries = { pane.open(it, WorkPaneKind.SERIES, detailPaneEnabled, onOpenSeries) },
                                onOpenMangaSeries = onOpenMangaSeries,
                                onRetry = viewModel::retrySection,
                                onLoadMore = more,
                                mangaTab = manga,
                            )
                            UserSection.RELATED -> SectionRelatedUsers(
                                paged = viewModel.relatedUsersPaged,
                                onOpenUser = onOpenUser,
                                onToggleFollow = viewModel::toggleFollowRelatedUser,
                                onRetry = viewModel::retrySection,
                                onLoadMore = more,
                            )
                        }
                    }
                }
            }
        },
        detailPane = {
            MixedWorkDetailPane(
                pane, stringResource(R.string.user_pane_placeholder), onOpenUser, onOpenViewer,
                onSearchTag, novelDetailPane, seriesDetailPane,
            )
        },
    )

    if (showBlockConfirm) {
        val targetName = user?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.user_title_default)
        ConfirmDialog(
            title = stringResource(R.string.user_block_confirm_title, targetName),
            message = stringResource(R.string.user_block_confirm_message),
            confirmText = stringResource(R.string.user_block),
            confirmEnabled = !isBlocking && !isBlocked,
            variant = ConfirmDialogVariant.DANGER,
            onConfirm = {
                showBlockConfirm = false
                viewModel.toggleBlock()
            },
            onDismiss = { showBlockConfirm = false },
        )
    }

    if (showBatchSheet) {
        user?.let { currentUser ->
            UserBatchDownloadSheet(
                user = currentUser,
                activeBatch = activeBatch,
                onStart = { spec ->
                    showBatchSheet = false
                    viewModel.startBatchDownload(spec)
                },
                onOpenDownloads = onOpenDownloads,
                onDismiss = { showBatchSheet = false },
            )
        }
    }
}
