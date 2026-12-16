package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.image.ZoomableImage
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.ViewerScrim
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.LocalIllustPages
import com.pixiv.reader.feature.user.state.LocalIllustViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext

@Composable
fun LocalIllustRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    viewModel: LocalIllustViewModel = hiltViewModel(),
) {
    val result by viewModel.album.collectAsStateWithLifecycle()
    val album = result
    var showBars by remember { mutableStateOf(true) }
    Box(
        modifier = Modifier.fillMaxSize().background(ViewerScrim),
        contentAlignment = Alignment.Center,
    ) {
        when {
            album == null -> CircularProgressIndicator(color = Color.White)
            album.pages.isEmpty() -> Text(
                text = stringResource(R.string.offline_image_missing),
                color = Color.White,
                modifier = Modifier.padding(Spacing.lg),
            )
            else -> key(album.pages) {
                LocalIllustPager(album, showBars) { showBars = !showBars }
            }
        }
        if (showBars) {
            Row(
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .background(ImageScrim).statusBarsPadding().padding(horizontal = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(CoreUiR.string.fullscreen_image_cd_back),
                        tint = Color.White,
                    )
                }
                Text(
                    text = album?.title.orEmpty().ifBlank { viewModel.illustId.toString() },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = { onOpenIllust(viewModel.illustId) }) {
                    Text(stringResource(R.string.offline_image_online_detail), color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun LocalIllustPager(album: LocalIllustPages, showBars: Boolean, onToggleBars: () -> Unit) {
    val pager = rememberPagerState(initialPage = album.initialIndex) { album.pages.size }
    var zoomedPage by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(album, pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { index ->
            withContext(Dispatchers.IO + NonCancellable) { album.savePosition(index) }
        }
    }
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pager,
            key = { album.pages[it].number },
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = pager.currentPage != zoomedPage,
        ) { index ->
            val page = album.pages[index]
            ZoomableImage(
                model = page.file,
                contentDescription = stringResource(R.string.offline_image_page, page.number, album.total),
                modifier = Modifier.fillMaxSize(),
                onZoomChanged = { zoomed ->
                    if (zoomed) zoomedPage = index
                    else if (index == zoomedPage) zoomedPage = null
                },
                onClick = onToggleBars,
            )
        }
        if (showBars) {
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(ImageScrim).navigationBarsPadding().padding(Spacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.offline_image_page, album.pages[pager.currentPage].number, album.total),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                )
                if (!album.singlePage && album.pages.size < album.total) {
                    Text(
                        text = stringResource(R.string.offline_image_partial, album.pages.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                    )
                }
            }
        }
    }
}
