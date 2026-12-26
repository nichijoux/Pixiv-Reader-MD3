package com.pixiv.reader.feature.illust

import com.pixiv.reader.core.detail.ui.BoundIllustDetail
import com.pixiv.reader.core.detail.ui.controls
import com.pixiv.reader.core.detail.ui.detailMessages
import com.pixiv.reader.core.ui.component.detail.rememberDetailSeed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.detail.state.IllustViewModel
import com.pixiv.reader.core.ui.component.detail.illustCoverKey
import com.pixiv.reader.core.ui.component.detail.previewHeroSeed
import com.pixiv.reader.core.ui.component.feedback.NotificationHost

@Composable
fun IllustDetailRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenComments: (Long) -> Unit,
    onOpenBookmarkUsers: (Long) -> Unit = {},
    onSearchTag: (String) -> Unit,
    viewModel: IllustViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val controls = viewModel.controls()
    val initialId = viewModel.illustId
    val seed = rememberDetailSeed(illustCoverKey(initialId))
    val messages = viewModel.detailMessages()
    val viewer = { index: Int -> onOpenViewer(state.id, index) }
    val comments = { onOpenComments(state.id) }
    IllustDetailPage(
        state, controls, seed, onBack, viewer, comments, viewModel::download,
        messages = { NotificationHost(messages) }, initialId = initialId, session = viewModel.browseSession,
        switch = viewModel::switchTo, cached = { viewModel.detail.cached(it)?.previewHeroSeed() }, requestFocus = true,
    ) { cover, paging, padding ->
        BoundIllustDetail(
            viewModel, state, controls, cover, viewer, onOpenUser, onOpenIllust, onSearchTag,
            comments, { onOpenBookmarkUsers(state.id) }, paging = paging, padding = padding,
        )
    }
}
