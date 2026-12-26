package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.ui.component.card.UserEntryCard
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.core.common.format.formatCountForNovel
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    val localBlocked by viewModel.isLocalBlocked.collectAsStateWithLifecycle()
    val pane = rememberWorkDetailState()
    val host = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, host)

    UserProfilePage(
        profile, viewModel.pages, viewModel.isSelf, localBlocked,
        viewModel.controls, viewModel.local, viewModel.blocks, viewModel.authors, onBack, viewModel.profile::reload,
        onOpenCover = onOpenCover,
        navigation = pages,
        formatCount = { formatCount(it) },
        formatCharacters = { formatCountForNovel(it) },
        pane = pane,
        preview = ::WorkDetailTarget,
        card = { entry, visible, dual, modifier, open ->
            UserEntryCard(
                entry, visible, pages, { open(entry.work) }, modifier,
                series = { pane.open(it, WorkPaneKind.SERIES, dual, pages::openSeries) },
            )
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
