package com.pixiv.reader.shared.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale

// 图片请求分别走 Android 的 Coil 和桌面的 ArtworkLoader，复用各自的鉴权、镜像与缓存。
typealias ArtworkRenderer = @Composable (
    url: String?, description: String?, modifier: Modifier, scale: ContentScale, progress: Boolean,
    transparent: Boolean, onLoaded: ((Int, Int) -> Unit)?, onFailed: (() -> Unit)?,
) -> Unit

val LocalArtworkImage = staticCompositionLocalOf<ArtworkRenderer> {
    error("Missing artwork image renderer")
}

@Composable
fun ArtworkImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    showProgress: Boolean = false,
    transparent: Boolean = false,
    onLoaded: ((Int, Int) -> Unit)? = null,
    onFailed: (() -> Unit)? = null,
) {
    LocalArtworkImage.current(url, contentDescription, modifier, contentScale, showProgress, transparent, onLoaded, onFailed)
}

val LocalReverseSearchMenu = staticCompositionLocalOf<@Composable (String?, () -> Unit, Boolean) -> Unit> {
    error("Missing reverse search menu")
}

@Composable
fun ReverseSearchMenu(imageUrl: String?, onDismiss: () -> Unit, enabled: Boolean = true) {
    LocalReverseSearchMenu.current(imageUrl, onDismiss, enabled)
}
