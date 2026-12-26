package com.pixiv.reader.core.ui.component.detail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import com.pixiv.reader.core.ui.component.image.UgoiraPlayback
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.common.model.PageSnapshot
import com.pixiv.reader.core.detail.state.DetailSnapshot
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.parse.ImageReverseSearch
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.common.model.cardCoverUrl

/** 通用以图搜图菜单项（SauceNAO / Ascii2D），供作品详情与全屏查看器复用。 */
@Composable
fun ReverseSearchMenuItems(
    imageUrl: String?,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    ReverseSearchItems(
        imageUrl, { ImageReverseSearch.saucenaoUrl(it) to ImageReverseSearch.ascii2dUrl(it) }, onDismiss, enabled,
    ) { targetUrl ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))) }
    }
}

@Composable
fun IllustDetailContent(
    state: DetailSnapshot<Illust>,
    controls: DetailControls,
    ugoiraLoader: UgoiraLoader?,
    related: PageSnapshot<Illust>,
    strings: IllustDetailStrings = defaultIllustDetailStrings(),
    onOpenViewer: (Int) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onDownload: () -> Unit,
    onOpenComments: () -> Unit,
    onOpenBookmarkUsers: (() -> Unit)? = null,
    seed: HeroSeed? = null,
    paging: IllustDetailPagingState = rememberIllustDetailPagingState(state.pages.size),
    inline: Boolean = true,
    padding: Dp = 0.dp,
    error: String? = null,
    onRetry: () -> Unit = {},
    onLoadMoreRelated: () -> Unit = {},
    onRetryRelated: () -> Unit = {},
    onToggleRelatedFavorite: ((Long, Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val filter = LocalContentFilter.current
    var failedAnimation by remember(state.id, state.source) { mutableStateOf(false) }
    ArtworkContent(
        state, controls, seed, strings, related, Illust::id, Illust::isGif, onRetryRelated, onLoadMoreRelated,
        onRetry, onDownload, onOpenViewer, onOpenComments, onOpenUser, onSearchTag, onOpenIllust, onOpenBookmarkUsers,
        count = { formatCount(it.toLong()) }, inline = inline, paging = paging, padding = padding,
        visible = if (filter.isActive) filter::accepts else null, error = error,
        placeholder = state.source?.cardCoverUrl(LocalIllustDisplayConfig.current.thumbQuality),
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
        animation = if (ugoiraLoader == null || failedAnimation) null else ({ width ->
            UgoiraPlayback(
                ugoiraLoader, state.id, Modifier.fillMaxSize(), with(LocalDensity.current) { width.roundToPx() },
                onFailure = { failedAnimation = true },
            )
        }),
    ) { item, rows, modifier ->
        IllustCard(
            item, { onOpenIllust(item.id) }, modifier, browseItems = { rows },
            onToggleFavorite = onToggleRelatedFavorite?.let { cb -> { fav -> cb(item.id, fav) } },
            onOpenAuthor = { item.user?.id?.let(onOpenUser) },
        )
    }
}
