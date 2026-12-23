package com.pixiv.reader.feature.user.ui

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
    val partial = current?.takeIf { !it.singlePage && it.pages.size in 1 until it.total }
    LocalIllustLayout(
        title = current?.title.orEmpty().ifBlank { viewModel.illustId.toString() },
        pages = current?.pages,
        initialIndex = current?.initialIndex ?: 0,
        total = current?.total ?: 0,
        partialNotice = partial?.let { pluralStringResource(R.plurals.offline_image_partial, it.pages.size, it.pages.size) },
        pageNumber = { it.number },
        onPageSettled = { index ->
            withContext(Dispatchers.IO + NonCancellable) { current?.savePosition(index) }
        },
        onBack = onBack,
        onOpenOnline = { onOpenIllust(viewModel.illustId) },
    ) { page, description, onZoomChanged, onToggleBars ->
        ZoomableImage(
            model = page.file,
            contentDescription = description,
            modifier = Modifier.fillMaxSize(),
            onZoomChanged = onZoomChanged,
            onClick = onToggleBars,
        )
    }
}
