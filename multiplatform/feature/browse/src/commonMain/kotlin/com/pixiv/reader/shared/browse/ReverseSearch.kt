package com.pixiv.reader.shared.browse

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.feature.discover.state.ReverseSearchError
import com.pixiv.reader.feature.discover.ui.ReverseSearchLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
fun ReverseSearch() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val account by app.accounts.state.collectAsState()
    val uid = account.active?.uid ?: 0L
    var apiKey by remember(uid) { mutableStateOf(app.accounts.sourceKey(uid)) }
    var selected by remember { mutableStateOf<SearchImage?>(null) }
    var pending by remember { mutableStateOf<SearchImage?>(null) }
    var results by remember { mutableStateOf<SourceResults?>(null) }
    var error by remember { mutableStateOf<ReverseSearchError?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun choose() {
        scope.launch {
            try {
                pending = app.actions.chooseImage()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                error = ReverseSearchError.EmptyImage
            }
        }
    }
    fun submit(image: SearchImage) {
        if (busy) return
        busy = true
        selected = image
        scope.launch {
            try {
                results = null
                error = null
                results = app.catalog.findSources(image, apiKey)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = when ((failure as? SourceSearchException)?.status) {
                    429 -> ReverseSearchError.RateLimited
                    401, 403 -> ReverseSearchError.InvalidApiKey
                    else -> ReverseSearchError.Generic("")
                }
            } finally {
                busy = false
            }
        }
    }
    ReverseSearchLayout(
        selected = selected != null,
        isLoading = busy,
        hasSearched = results != null,
        matches = results?.matches.orEmpty(),
        error = error,
        longRemaining = results?.remaining,
        apiKey = apiKey,
        onSaveApiKey = { key ->
            app.runTask {
                if (uid > 0L) app.accounts.saveSourceKey(uid, key)
                apiKey = key.trim()
            }
        },
        onOpenIllust = { app.navigate(Destination.Detail(Work(it, Kind.ILLUST, "", Creator(0, "")))) },
        onOpenUser = { app.navigate(Destination.Detail(Work(it, Kind.USER, "", Creator(it, "")))) },
        onPickImage = ::choose,
        onRetry = { selected?.let(::submit) ?: choose() },
        onBack = app.back,
        onOpenExternal = { link -> app.runTask { app.actions.openLink(link) } },
        engines = app.actions.imageSearchLinks(""),
        percentage = { similarity ->
            val tenths = (similarity * 10).roundToInt()
            "${tenths / 10}.${tenths % 10}%"
        },
        image = { url, description, modifier ->
            val artwork = LocalArtwork.current
            val local = selected
            val bitmap by produceState<ImageBitmap?>(null, url, local) {
                value = null
                try {
                    val bytes = if (url == null) local?.jpeg else app.catalog.sourceThumbnail(url)
                    if (bytes != null) value = artwork.fromBytes(bytes)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // 外站缩略图不可用时保留结果卡片、作者和来源链接。
                }
            }
            val preview = bitmap
            if (preview == null) Box(modifier) else Image(preview, description, modifier, contentScale = ContentScale.Crop)
        },
    )
    pending?.let { image ->
        BackHandler { pending = null }
        ConfirmDialog(
            title = stringResource(Res.string.reverse_search_title),
            message = stringResource(Res.string.desktop_reverse_privacy),
            confirmText = stringResource(Res.string.desktop_reverse_upload),
            onDismiss = { pending = null },
            onConfirm = { pending = null; submit(image) },
        )
    }
}
