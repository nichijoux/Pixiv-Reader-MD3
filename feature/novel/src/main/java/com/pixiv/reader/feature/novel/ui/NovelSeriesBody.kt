package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.core.common.format.formatCountForNovel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.novel.state.NovelSeriesViewModel

@Composable
internal fun NovelSeriesBody(
    viewModel: NovelSeriesViewModel,
    onBack: (() -> Unit)?,
    onOpenNovel: (Long) -> Unit,
    onOpenCover: (String) -> Unit,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenSeries: (Long) -> Unit,
) {
    val host = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, host)
    val follow by viewModel.authorFollowState.collectAsStateWithLifecycle()
    val watch by viewModel.watchlistState.collectAsStateWithLifecycle()
    val exports by viewModel.exportState.collectAsStateWithLifecycle()
    val target by viewModel.session.target.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        NovelSeriesPage(
            viewModel.session, onBack, watch, viewModel::toggleWatchlist,
            follow.isOn, follow.inFlight, viewModel::toggleFollowAuthor,
            onOpenUser, { _, cover -> onOpenCover(cover) }, { formatCountForNovel(it) }, exports,
            download = { _, _, dismiss ->
                DownloadSheet(
                    exports = exports.forSelection(null, target),
                    directory = viewModel.directory,
                    isSeriesPage = true,
                    hasSeries = true,
                    onFormat = { format, selected ->
                        if (selected != null) viewModel.export(format, selected)
                        dismiss()
                    },
                    onDismiss = dismiss,
                )
            },
        ) { novel, modifier ->
            NovelCard(
                novel = novel.toCardData(),
                onClick = { onOpenNovel(novel.id) },
                onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
                onToggleFavorite = { viewModel.toggleNovelFavorite(novel.id, it) },
                onTagClick = onSearchTag,
                onSeriesClick = onOpenSeries,
                modifier = modifier,
            )
        }
        NotificationHost(host, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}
