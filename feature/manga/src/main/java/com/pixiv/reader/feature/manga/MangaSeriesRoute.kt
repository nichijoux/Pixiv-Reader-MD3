package com.pixiv.reader.feature.manga

import androidx.compose.runtime.LaunchedEffect
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.grid.GridIllustCard
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState

@Composable
fun MangaSeriesRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: MangaSeriesViewModel = hiltViewModel(),
) {
    val watch by viewModel.watchlistState.collectAsStateWithLifecycle()
    val host = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, host)
    val session = viewModel.session
    val filter = LocalContentFilter.current
    LaunchedEffect(session, filter) {
        session.select(session.target.value, FeedFilter(content = filter))
    }
    MangaSeriesPage(
        session, watch, viewModel::toggleWatchlist, onBack, onOpenIllust, onOpenUser,
        authorId = { it.user?.id },
        notifications = { NotificationHost(host, modifier = it) },
    ) { image, visible ->
        GridIllustCard(image, visible, onOpenIllust, null, onOpenUser, null)
    }
}
