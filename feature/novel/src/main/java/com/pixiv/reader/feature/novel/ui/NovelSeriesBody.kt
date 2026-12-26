package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.core.ui.component.card.novelCards
import com.pixiv.reader.shared.PageActions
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
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.novel.state.NovelSeriesViewModel

@Composable
internal fun NovelSeriesBody(
    viewModel: NovelSeriesViewModel,
    pages: PageActions,
    onBack: (() -> Unit)?,
    onOpenCover: (String) -> Unit,
    onOpenNovel: (Long) -> Unit = pages::openNovel,
    onOpenSeries: (Long) -> Unit = pages::openSeries,
    onSearchTag: (String) -> Unit = pages::searchNovelTag,
) {
    val host = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, host)
    val exports by viewModel.exportState.collectAsStateWithLifecycle()
    val target by viewModel.session.target.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        NovelSeriesPage(
            viewModel.session, onBack, viewModel.controls,
            novelCards(pages), { _, cover -> onOpenCover(cover) }, exports = exports,
            open = { onOpenNovel(it.id) }, favorite = viewModel::toggleFavorite,
            tag = onSearchTag, series = onOpenSeries,
            download = { _, _, dismiss ->
                DownloadSheet(
                    exports = exports.forSelection(null, target),
                    directory = viewModel.directory,
                    isSeriesPage = true,
                    onFormat = { format, selected ->
                        if (selected != null) viewModel.export(format, selected)
                    },
                    onDismiss = dismiss,
                )
            },
        )
        NotificationHost(host, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}
