package com.pixiv.reader.feature.illust

import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.core.detail.ui.BoundIllustDetail
import com.pixiv.reader.core.detail.ui.detailMessages
import com.pixiv.reader.core.ui.component.detail.rememberDetailSeed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.detail.state.IllustViewModel
import com.pixiv.reader.core.ui.component.detail.illustCoverKey
import com.pixiv.reader.core.ui.component.feedback.NotificationHost

@Composable
fun IllustDetailRoute(
    pages: PageActions,
    onOpenComments: (Long) -> Unit,
    viewModel: IllustViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val messages = viewModel.detailMessages()
    BoundIllustDetail(
        viewModel, state, rememberDetailSeed(illustCoverKey(viewModel.illustId)), pages,
        pages::openIllust, pages::searchIllustTag, { onOpenComments(state.id) },
        { pages.openBookmarkUsers(state.id) }, onBack = pages.back, messages = { NotificationHost(messages) },
    )
}
