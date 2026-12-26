package com.pixiv.reader.core.ui.component.detail

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.ugoira.UgoiraFrame
import com.pixiv.reader.core.network.ugoira.UgoiraState
import com.pixiv.reader.core.ui.component.image.UgoiraPlayer
import com.pixiv.reader.core.ui.component.image.UgoiraProgress

@Composable
fun IllustPagePager(
    pages: List<IllustPageInfo>,
    onPageChange: (Int) -> Unit,
    onOpenViewer: (Int) -> Unit,
    ugoiraState: UgoiraState<List<UgoiraFrame>> = UgoiraState.Idle,
    strings: IllustDetailStrings,
    illustId: Long? = null,
    placeholderUrl: String? = null,
    fallbackRatio: Float? = null,
    seed: HeroSeed? = null,
    state: PagerState? = null,
    onDoubleTapFavorite: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    ArtworkPager(
        pages = pages, onPageChange = onPageChange, onOpenViewer = onOpenViewer,
        loadingAnimation = ugoiraState is UgoiraState.Loading, playingAnimation = ugoiraState is UgoiraState.Ready,
        strings = strings, illustId = illustId, placeholderUrl = placeholderUrl, fallbackRatio = fallbackRatio,
        seed = seed, state = state, onDoubleTapFavorite = onDoubleTapFavorite,
        image = { url, loaded, failed ->
            val request = remember(context, url) {
                ImageRequest.Builder(context).data(url).precision(Precision.INEXACT).build()
            }
            AsyncImage(
                model = request, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
                onSuccess = { image ->
                    val drawable = image.result.drawable
                    loaded(drawable.intrinsicWidth, drawable.intrinsicHeight)
                },
                onError = { failed() },
            )
        },
        animation = { width ->
            when (ugoiraState) {
                is UgoiraState.Ready -> UgoiraPlayer(
                    frames = ugoiraState.value, modifier = Modifier.fillMaxSize(),
                    maxDecodeSize = with(LocalDensity.current) { width.roundToPx() }, contentScale = ContentScale.Fit,
                )
                is UgoiraState.Loading -> UgoiraProgress(ugoiraState.progress, Modifier.fillMaxSize())
                UgoiraState.Idle, UgoiraState.Failed -> Unit
            }
        },
    )
}
