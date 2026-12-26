package com.pixiv.reader.feature.watchlist

import com.pixiv.reader.core.ui.component.card.seriesCard
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState

@Composable
fun WatchlistRoute(
    onBack: () -> Unit,
    initialType: WatchlistSegment = WatchlistSegment.NOVEL,
    onOpenSeries: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit = {},
    viewModel: WatchlistViewModel = hiltViewModel(),
) {
    val covers by viewModel.mangaCovers.collectAsStateWithLifecycle()
    val infos by viewModel.novelInfos.collectAsStateWithLifecycle()
    val host = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, host)
    WatchlistPage(
        viewModel.session, initialType == WatchlistSegment.MANGA, onBack, viewModel::enrich,
        data = { row ->
            if (row.novelSeries) row.seriesCard(infos[row.id])
            else row.seriesCard(mangaCover = covers[row.id])
        },
        characters = { formatCountForNovel(it) },
        onOpenSeries = onOpenSeries, onOpenIllust = onOpenIllust,
        onRemove = viewModel::removeWatchlist,
        messages = { NotificationHost(host, modifier = Modifier.navigationBarsPadding()) },
    )
}
