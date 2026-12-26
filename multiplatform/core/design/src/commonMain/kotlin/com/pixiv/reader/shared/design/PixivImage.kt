package com.pixiv.reader.shared.design

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.image.PixivImageLoadingContent
import com.pixiv.reader.core.ui.component.image.ViewerLoading
import com.pixiv.reader.core.ui.component.image.ViewerRetry
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import com.pixiv.reader.shared.DownloadPage

interface Frames {
    val count: Int
    fun duration(index: Int): Int
    suspend fun frame(index: Int): ImageBitmap
    fun close() = Unit
}

interface ArtworkLoader {
    val canSetWallpaper: Boolean get() = false
    suspend fun setWallpaper(url: String, valid: suspend () -> Boolean): Boolean = false
    suspend fun fromBytes(bytes: ByteArray): ImageBitmap
    suspend fun load(url: String): ImageBitmap
    suspend fun load(page: DownloadPage): ImageBitmap
    suspend fun animation(info: com.pixiv.reader.shared.AnimationInfo): Frames
}

val LocalArtwork = staticCompositionLocalOf<ArtworkLoader> { error("Missing ArtworkLoader") }

@Composable
fun PixivImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    showProgress: Boolean = false,
    downloaded: DownloadPage? = null,
    onLoaded: ((Int, Int) -> Unit)? = null,
    transparent: Boolean = false,
    pageNumber: Int? = null,
    onFailed: (() -> Unit)? = null,
) {
    if (downloaded == null && url.isNullOrBlank()) {
        if (onFailed != null) LaunchedEffect(url) { onFailed() }
        Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))
        return
    }
    val loader = LocalArtwork.current
    val source = downloaded ?: url
    var attempt by remember(source, loader) { mutableIntStateOf(0) }
    var failed by remember(source, loader, attempt) { mutableStateOf(false) }
    var bitmap by remember(source, loader) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(source, loader, attempt) {
        if (downloaded != null || !url.isNullOrBlank()) {
            try {
                bitmap = if (downloaded != null) loader.load(downloaded) else loader.load(requireNotNull(url))
            } catch (e: CancellationException) {
                if (isActive) failed = true
                throw e
            } catch (_: Exception) {
                failed = true
            }
        }
    }
    val result = bitmap
    if (result != null && onLoaded != null) {
        LaunchedEffect(result) { onLoaded(result.width, result.height) }
    }
    val background = if (transparent) modifier else modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)
    Box(background, Alignment.Center) {
        when {
            result != null -> Image(result, contentDescription, Modifier.fillMaxSize(), contentScale = contentScale)
            failed && onFailed != null -> LaunchedEffect(source, attempt) { onFailed() }
            failed && transparent -> ViewerRetry(
                onRetry = { attempt++ },
                overlayLabel = if (downloaded != null) stringResource(Res.string.offline_image_missing) else null,
            )
            failed -> IconButton(onClick = { attempt++ }) {
                Icon(Icons.Filled.Refresh, stringResource(Res.string.retry), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            showProgress && transparent -> ViewerLoading(pageNumber = pageNumber)
            showProgress -> PixivImageLoadingContent(MaterialTheme.colorScheme.surfaceContainerHigh)
        }
    }
}
