package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.ui.component.card.CreatorProfileCard
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.card.toCreatorProfile
import com.pixiv.reader.shared.novelCard
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.PixivConstants
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.comment.ui.MixedWorkDetailPane
import com.pixiv.reader.core.comment.ui.NovelPaneSlot
import com.pixiv.reader.core.comment.ui.SeriesPaneSlot
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.UserViewModel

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
    val profile by viewModel.profile.state.collectAsStateWithLifecycle()
    val follow by viewModel.followState.collectAsStateWithLifecycle()
    val block by viewModel.blockState.collectAsStateWithLifecycle()
    val canToggleBlock by viewModel.canToggleBlock.collectAsStateWithLifecycle()
    val localBlocked by viewModel.isLocalBlocked.collectAsStateWithLifecycle()
    val pane = rememberWorkDetailState()
    val host = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, host)

    UserProfilePage(
        profile, viewModel.pages, viewModel.isSelf, follow.isOn, follow.inFlight, localBlocked,
        block.isOn, block.inFlight || !canToggleBlock,
        onBack, viewModel.profile::reload,
        toggleFollow = { viewModel.toggleFollow(if (it) PixivConstants.RESTRICT_PRIVATE else PixivConstants.RESTRICT_PUBLIC) },
        toggleBlock = viewModel::toggleBlock,
        toggleLocalBlock = viewModel::toggleLocalBlock,
        onOpenCover = onOpenCover,
        onOpenUserBookmarks = onOpenUserBookmarks,
        onOpenUserFollowing = onOpenUserFollowing,
        formatCount = { formatCount(it) },
        formatCharacters = { formatCountForNovel(it) },
        selected = pane.selected, closeDetail = pane::close, backDetail = pane::back,
        openSeries = { row, dual ->
            if (row.novelSeries) pane.open(row.id, WorkPaneKind.SERIES, dual, onOpenSeries)
            else onOpenMangaSeries(row.id)
        },
        openAuthor = onOpenUser,
        card = { entry, visible, dual, modifier ->
            val work = entry.work
            when {
                work.isImage -> UserArtwork(
                    entry, visible, { pane.open(it, WorkPaneKind.ILLUST, dual, onOpenIllust) },
                    onOpenUser, viewModel::toggleIllustFavorite,
                )
                work.isNovel -> NovelCard(
                    novel = work.novelCard(),
                    onClick = { pane.open(work.id, WorkPaneKind.NOVEL, dual, onOpenNovel) },
                    onOpenAuthor = { if (work.creator.id > 0) onOpenUser(work.creator.id) },
                    onToggleFavorite = { viewModel.toggleNovelFavorite(work.id, it) },
                    onTagClick = onNovelSearchTag ?: onSearchTag,
                    onSeriesClick = { pane.open(it, WorkPaneKind.SERIES, dual, onOpenSeries) },
                    modifier = modifier,
                )
                else -> CreatorProfileCard(
                    profile = work.toCreatorProfile(),
                    onToggleFollow = { viewModel.toggleFollowRelatedUser(work.id, it) },
                    onClick = { onOpenUser(work.id) },
                )
            }
        },
        detailPane = {
            MixedWorkDetailPane(
                pane, stringResource(R.string.user_pane_placeholder), onOpenUser, onOpenViewer,
                onSearchTag, novelDetailPane, seriesDetailPane,
            )
        },
        batch = { user, dismiss ->
            val active by viewModel.activeBatch.collectAsStateWithLifecycle()
            UserBatchDownloadSheet(
                user, activeBatch = active,
                onStart = { spec ->
                    dismiss()
                    viewModel.startBatchDownload(spec)
                },
                onOpenDownloads = onOpenDownloads,
                onDismiss = dismiss,
            )
        },
        messages = { NotificationHost(host, modifier = Modifier.navigationBarsPadding()) },
    )
}
