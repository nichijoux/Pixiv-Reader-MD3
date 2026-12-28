package com.pixiv.reader.feature.comic.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.network.model.chapter
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.theme.SystemBarsEffect
import com.pixiv.reader.feature.comic.state.ComicPageUi
import com.pixiv.reader.feature.comic.state.ComicReaderUiState
import com.pixiv.reader.feature.comic.state.ComicReaderViewModel

/**
 * 沉浸式竖向连续滚动（条漫）；页级失败可单页重试，末尾提供「下一话」续读入口。
 */
@Composable
fun ComicReaderRoute(
    onBack: () -> Unit,
    onOpenNext: (Long) -> Unit,
    viewModel: ComicReaderViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val hostState = rememberNotificationHostState()

    SystemBarsEffect(darkIcons = false, visible = false)

    UiMessageEffect(viewModel.message, hostState)

    val chapter = when (val value = state) {
        ComicReaderUiState.Loading -> LoadState.Loading
        is ComicReaderUiState.Error -> LoadState.Error(value.message)
        is ComicReaderUiState.Ready -> LoadState.Content(value)
    }
    ComicReaderLayout(
        state = chapter,
        onRetry = viewModel::load,
        notifications = { NotificationHost(hostState) },
    ) { ready ->
        ComicReaderPager(
            episodeId = ready.episode.id,
            workTitle = ready.episode.workTitle.orEmpty(),
            title = ready.episode.title.orEmpty(),
            nextEpisode = ready.episode.nextEpisode?.chapter(),
            pageCount = ready.pages.size,
            onBack = onBack,
            onOpenNext = onOpenNext,
        ) { index ->
            val meta = ready.episode.pages.orEmpty().getOrNull(index)
            val status by key(ready, index) { ready.pages[index].collectAsStateWithLifecycle() }
            val page = when (val item = status) {
                ComicPageUi.Loading -> LoadState.Loading
                ComicPageUi.Failed -> LoadState.Error()
                is ComicPageUi.Ready -> LoadState.Content(item.file)
            }
            ComicReaderPage(
                page = page,
                width = meta?.width ?: 3,
                height = meta?.height ?: 4,
                onRetry = { viewModel.retryPage(index) },
            ) { file ->
                AsyncImage(
                    model = file,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillWidth,
                )
            }
        }
    }
}
