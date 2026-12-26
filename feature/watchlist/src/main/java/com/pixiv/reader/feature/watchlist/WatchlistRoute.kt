package com.pixiv.reader.feature.watchlist

import com.pixiv.reader.shared.PageActions
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState

@Composable
fun WatchlistRoute(
    pages: PageActions,
    initialType: WatchlistSegment = WatchlistSegment.NOVEL,
    viewModel: WatchlistViewModel = hiltViewModel(),
) {
    val host = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, host)
    WatchlistPage(
        viewModel.session, initialType == WatchlistSegment.MANGA, pages.back,
        mangaCoverOnly = true,
        characters = { formatCountForNovel(it) },
        onOpenSeries = pages::openSeries, onOpenIllust = pages::openIllust,
        controls = viewModel.controls,
        messages = { NotificationHost(host, modifier = Modifier.navigationBarsPadding()) },
    )
}
