package com.pixiv.reader.shared.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale

// 图片请求分别走 Android 的 Coil 和桌面的 ArtworkLoader，复用各自的鉴权、镜像与缓存。
val LocalArtworkImage = staticCompositionLocalOf<@Composable (String?, String?, Modifier, ContentScale, Boolean) -> Unit> {
    error("Missing artwork image renderer")
}

@Composable
fun ArtworkImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    showProgress: Boolean = false,
) {
    LocalArtworkImage.current(url, contentDescription, modifier, contentScale, showProgress)
}

val LocalReverseSearchMenu = staticCompositionLocalOf<@Composable (String?, () -> Unit, Boolean) -> Unit> {
    error("Missing reverse search menu")
}

@Composable
fun ReverseSearchMenu(imageUrl: String?, onDismiss: () -> Unit, enabled: Boolean = true) {
    LocalReverseSearchMenu.current(imageUrl, onDismiss, enabled)
}
