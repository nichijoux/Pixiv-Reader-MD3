package com.pixiv.reader.feature.manga

import com.pixiv.reader.core.ui.component.card.illustCards
import com.pixiv.reader.shared.PageActions
import androidx.compose.runtime.LaunchedEffect
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState

@Composable
fun MangaSeriesRoute(
    pages: PageActions,
    viewModel: MangaSeriesViewModel = hiltViewModel(),
) {
    val host = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, host)
    val session = viewModel.session
    val filter = LocalFeedFilter.current.content
    LaunchedEffect(session, filter) {
        session.select(session.target.value, FeedFilter(content = filter))
    }
    MangaSeriesPage(
        session, viewModel.controls, illustCards(pages), allowFavorite = false,
        authorId = { it.user?.id },
        notifications = { NotificationHost(host, modifier = it) },
    )
}
