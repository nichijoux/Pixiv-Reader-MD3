package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.detail.ui.controls
import com.pixiv.reader.core.detail.ui.detailMessages
import com.pixiv.reader.core.detail.ui.errorText
import com.pixiv.reader.core.ui.component.detail.rememberDetailSeed
import com.pixiv.reader.core.ui.component.image.PixivImage
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
    onBack: () -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenReader: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onOpenComments: (Long) -> Unit,
    onSearchTag: (String) -> Unit = {},
    viewModel: NovelViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val seed = rememberDetailSeed(novelCoverKey(novelId))
    val messages = viewModel.detailMessages()
    BoundNovelDetail(
        viewModel, state, seed, onBack, onOpenNovel, onOpenReader, onOpenUser, onOpenSeries, onSearchTag,
        onComments = { onOpenComments(novelId) }, messages = { NotificationHost(messages) },
    )
}

@Composable
internal fun BoundNovelDetail(
    viewModel: NovelViewModel,
    state: DetailSnapshot<Novel>,
    seed: HeroSeed?,
    onBack: (() -> Unit)?,
    onOpenNovel: (Long) -> Unit,
    onOpenReader: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onComments: () -> Unit,
    messages: @Composable () -> Unit = {},
) {
    val rules by viewModel.directory.rules.collectAsStateWithLifecycle()
    val exports by viewModel.exportState.collectAsStateWithLifecycle()
    val current = exports.forSelection(state.work?.id, state.work?.seriesId)
    var download by rememberSaveable(state.id) { mutableStateOf(false) }
    NovelDetailPage(
        state, seed, viewModel.controls(), rules, current, viewModel.errorText(state.error),
        viewModel::load, onBack, onOpenNovel, onOpenReader, onOpenUser, onOpenSeries, onSearchTag,
        onDownload = { download = true }, onComments = onComments, count = { formatCountForNovel(it) },
        image = { url, title, transparent ->
            PixivImage(url = url, contentDescription = title, modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop, placeholderColor = if (transparent) Color.Transparent else null)
        },
        messages = messages,
    )
    NovelDetailDownloadSheet(
        visible = download && state.work != null, exports = current, directory = viewModel.directory,
        onExport = { format, selected ->
            viewModel.export(format, selected)
            download = false
        },
        onDismiss = { download = false },
    )
}
