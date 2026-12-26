package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.pixiv.reader.core.ui.theme.ViewerScrim
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.feature.viewer.rememberViewerSession
import com.pixiv.reader.feature.viewer.DisplayPages
import com.pixiv.reader.feature.viewer.ViewerBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.image.ZoomableImage
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.LocalIllustViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

@Composable
fun LocalIllustRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    viewModel: LocalIllustViewModel = hiltViewModel(),
) {
    val album by viewModel.album.collectAsStateWithLifecycle()
    val current = album
    val partial = current?.takeIf { it.order.partial }
    val pages = current?.pages.orEmpty()
    val viewer = current?.let {
        rememberViewerSession(it, it.initialIndex, it.pages.size, ViewerOrientation.HORIZONTAL)
    }
    Box(Modifier.fillMaxSize().background(ViewerScrim), contentAlignment = Alignment.Center) {
        when {
            current == null || viewer == null -> CircularProgressIndicator(color = Color.White)
            pages.isEmpty() -> Text(stringResource(R.string.offline_image_missing), Modifier.padding(Spacing.lg), color = Color.White)
            else -> viewer.DisplayPages(pages, onBack, skipInitial = true, save = { index ->
                withContext(Dispatchers.IO + NonCancellable) { current.savePosition(index) }
            }) { index, _ ->
                val page = pages[index]
                ZoomableImage(
                    model = page.file,
                    contentDescription = stringResource(R.string.offline_image_page, page.number, current.total),
                    modifier = Modifier.fillMaxSize(),
                    onZoomChanged = { viewer.setZoomed(index, it) },
                    onClick = viewer::toggleBars,
                )
            }
        }
        ViewerBars(
            title = current?.title.orEmpty().ifBlank { viewModel.illustId.toString() },
            currentIndex = viewer?.position?.currentPage ?: 0, pageCount = pages.size,
            showBars = viewer?.bars != false, scrubberExpanded = viewer?.scrubber == true, onBack = onBack,
            onToggleScrubber = { viewer?.let { it.scrubber = !it.scrubber } },
            onJumpToPage = { viewer?.position?.jump(it) }, offlinePages = current?.order,
            partialNotice = partial?.let { pluralStringResource(R.plurals.offline_image_partial, it.pages.size, it.pages.size) },
            onOpenOnline = { onOpenIllust(viewModel.illustId) },
        )
    }
}
