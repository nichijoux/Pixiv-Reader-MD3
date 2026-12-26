package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.ui.component.card.userCards
import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.shared.PageActions
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.comment.ui.MixedWorkDetailPane
import com.pixiv.reader.core.comment.ui.NovelPaneSlot
import com.pixiv.reader.core.comment.ui.SeriesPaneSlot
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.UserViewModel

@Composable
fun UserRoute(
    pages: PageActions,
    initial: UserList,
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
        viewModel.controls, viewModel.local, viewModel.blocks, viewModel.authors, pages.back, viewModel.profile::reload,
        onOpenCover = onOpenCover,
        initial = initial,
        observe = { it.collectAsStateWithLifecycle().value },
        cards = userCards(pages),
        formatCount = { formatCount(it) },
        pane = pane,
        detailPane = {
            MixedWorkDetailPane(
                pane, stringResource(R.string.user_pane_placeholder), pages,
                pages::searchIllustTag, novelDetailPane, seriesDetailPane,
            )
        },
        activeBatch = { viewModel.activeBatch.collectAsStateWithLifecycle().value != null },
        excludeAdult = LocalFeedFilter.current.content.hideR18,
        startBatch = viewModel::startBatchDownload,
        messages = { NotificationHost(host, modifier = Modifier.navigationBarsPadding()) },
    )
}
