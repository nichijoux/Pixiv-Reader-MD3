package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.detail.ui.controls
import com.pixiv.reader.core.detail.ui.detailMessages
import com.pixiv.reader.core.detail.ui.errorText
import com.pixiv.reader.core.ui.component.detail.rememberDetailSeed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import com.pixiv.reader.core.ui.component.detail.novelCoverKey
import com.pixiv.reader.core.ui.component.feedback.NotificationHost

@Composable
fun NovelDetailRoute(
    novelId: Long,
    pages: PageActions,
    onOpenReader: (Long) -> Unit,
    onOpenComments: (Long) -> Unit,
    viewModel: NovelViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val seed = rememberDetailSeed(novelCoverKey(novelId))
    val messages = viewModel.detailMessages()
    BoundNovelDetail(
        viewModel, state, seed, pages, onBack = pages.back, onOpenReader = onOpenReader,
        onComments = { onOpenComments(novelId) }, messages = { NotificationHost(messages) },
    )
}

@Composable
internal fun BoundNovelDetail(
    viewModel: NovelViewModel,
    state: DetailSnapshot<Novel>,
    seed: HeroSeed?,
    pages: PageActions,
    onBack: (() -> Unit)? = null,
    onOpenNovel: (Long) -> Unit = pages::openNovel,
    onOpenReader: (Long) -> Unit = pages::openReader,
    onOpenSeries: (Long) -> Unit = pages::openSeries,
    onSearchTag: (String) -> Unit = pages::searchNovelTag,
    onComments: () -> Unit,
    messages: @Composable () -> Unit = {},
) {
    val rules by viewModel.directory.rules.collectAsStateWithLifecycle()
    val exports by viewModel.exportState.collectAsStateWithLifecycle()
    val current = exports.forSelection(state.work?.id, state.work?.seriesId)
    NovelDetailPage(
        state, seed, viewModel.controls(), rules, current, viewModel.errorText(state.error),
        viewModel::load, onBack, pages, onOpenNovel, onOpenReader, onOpenSeries, onSearchTag,
        download = { dismiss ->
            DownloadSheet(
                directory = viewModel.directory, exports = current, isSeriesPage = false,
                onFormat = { format, selected -> viewModel.export(format.name, selected) }, onDismiss = dismiss,
            )
        },
        onMoreSeries = viewModel.detail::moreSeries,
        onComments = onComments, count = { formatCountForNovel(it) },
        messages = messages,
    )
}
