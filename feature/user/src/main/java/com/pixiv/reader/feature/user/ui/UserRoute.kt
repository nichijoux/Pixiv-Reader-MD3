package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.shared.PageActions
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
import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.UserViewModel

@Composable
fun UserRoute(
    onBack: () -> Unit,
    pages: PageActions,
    onOpenViewer: (Long, Int) -> Unit,
    onOpenCover: (String) -> Unit,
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
        navigation = pages,
        formatCount = { formatCount(it) },
        formatCharacters = { formatCountForNovel(it) },
        pane = pane,
        preview = ::WorkDetailTarget,
        card = { entry, visible, dual, modifier, open ->
            val work = entry.work
            when {
                work.isImage -> UserArtwork(
                    entry, visible, { open(work) },
                    pages::openUser, viewModel::toggleIllustFavorite,
                )
                work.isNovel -> NovelCard(
                    novel = work.novelCard(),
                    onClick = { open(work) },
                    onOpenAuthor = { pages.openUser(work.creator.id) },
                    onToggleFavorite = { viewModel.toggleNovelFavorite(work.id, it) },
                    onTagClick = pages::searchNovelTag,
                    onSeriesClick = { pane.open(it, WorkPaneKind.SERIES, dual, pages::openSeries) },
                    modifier = modifier,
                )
                else -> CreatorProfileCard(
                    profile = work.toCreatorProfile(),
                    onToggleFollow = { viewModel.toggleFollowRelatedUser(work.id, it) },
                    onClick = { open(work) },
                )
            }
        },
        detailPane = {
            MixedWorkDetailPane(
                pane, stringResource(R.string.user_pane_placeholder), pages::openUser, onOpenViewer,
                pages::searchIllustTag, novelDetailPane, seriesDetailPane,
            )
        },
        batch = { user, dismiss ->
            val active by viewModel.activeBatch.collectAsStateWithLifecycle()
            UserBatchDownloadSheet(
                user, activeBatch = active,
                onStart = viewModel::startBatchDownload,
                onOpenDownloads = pages::openDownloads,
                onDismiss = dismiss,
            )
        },
        messages = { NotificationHost(host, modifier = Modifier.navigationBarsPadding()) },
    )
}
