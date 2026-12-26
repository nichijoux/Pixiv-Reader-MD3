package com.pixiv.reader.core.ui.component.image

import androidx.compose.runtime.LaunchedEffect
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import coil.size.Precision

/**
 * Pixiv 统一图片加载入口（走全局 `SingletonImageLoader`，自动注入 pximg.net Referer 避免 403）。
 * [showProgress] 开启时展示不确定进度条（Coil 2 无字节级进度）与断图占位。
 */
@Composable
fun PixivImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholderColor: Color? = null,
    showProgress: Boolean = false,
    onLoaded: ((Int, Int) -> Unit)? = null,
    onFailed: (() -> Unit)? = null,
) {
    val placeholder = placeholderColor ?: MaterialTheme.colorScheme.surfaceContainerHigh
    if (url.isNullOrBlank()) {
        if (onFailed != null) LaunchedEffect(url) { onFailed() }
        Box(modifier = modifier.background(placeholder))
        return
    }
    val context = LocalContext.current
    // INEXACT 允许用内存缓存中更大的位图满足较小目标尺寸，避免容器宽度动画时逐帧重启解码导致闪烁
    val model = remember(context, url) {
        ImageRequest.Builder(context)
            .data(url)
            .precision(Precision.INEXACT)
            .build()
    }
    fun success(state: AsyncImagePainter.State.Success) {
        val image = state.result.drawable
        onLoaded?.invoke(image.intrinsicWidth, image.intrinsicHeight)
    }
    fun failure(state: AsyncImagePainter.State.Error) {
        if (onFailed != null) onFailed()
        else Log.w(LOG_TAG, "图片加载失败 ${state.result.throwable.javaClass.simpleName}")
    }
    if (showProgress) {
        SubcomposeAsyncImage(
            model = model,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
            onState = { state ->
                when (state) {
                    is AsyncImagePainter.State.Success -> success(state)
                    is AsyncImagePainter.State.Error -> failure(state)
                    else -> Unit
                }
            },
        ) {
            when (painter.state) {
                is AsyncImagePainter.State.Success -> SubcomposeAsyncImageContent()
                else -> ImageFeedback(painter.state is AsyncImagePainter.State.Error, showProgress, placeholder)
            }
        }
    } else {
        val placeholderPainter = remember(placeholder) { ColorPainter(placeholder) }
        AsyncImage(
            model = model,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
            placeholder = placeholderPainter,
            error = placeholderPainter,
            onSuccess = ::success,
            onError = ::failure,
        )
    }
}

private const val LOG_TAG = "PixivImage"
