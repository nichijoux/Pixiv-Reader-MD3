package com.pixiv.reader.feature.viewer

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.SwipeDown
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewStream
import androidx.compose.ui.graphics.vector.ImageVector
import com.pixiv.reader.core.common.config.ViewerOrientation

internal enum class ViewerGestureHintKind(
    val icon: ImageVector,
    @param:StringRes val textRes: Int,
) {
    ZOOM_AND_QUICK_MENU(Icons.Filled.TouchApp, R.string.viewer_hint_zoom_menu),
    SEAMLESS_CANVAS(Icons.Filled.ViewStream, R.string.viewer_hint_seamless),
    UGOIRA_EXPORT(Icons.Filled.Gif, R.string.viewer_hint_ugoira),
    MULTIPAGE_SCRUBBER(Icons.Filled.LinearScale, R.string.viewer_hint_multipage),
    PAGING_OPTIONS(Icons.Filled.Tune, R.string.viewer_hint_paging_options),
    PULL_DISMISS(Icons.Filled.SwipeDown, R.string.viewer_hint_pull_dismiss),
}

internal fun buildViewerGestureHints(
    isGif: Boolean,
    pageCount: Int,
    orientation: ViewerOrientation,
): List<ViewerGestureHintKind> = when {
    isGif -> listOf(
        ViewerGestureHintKind.UGOIRA_EXPORT,
        ViewerGestureHintKind.PULL_DISMISS,
    )
    orientation == ViewerOrientation.SEAMLESS && pageCount > 1 -> listOf(
        ViewerGestureHintKind.SEAMLESS_CANVAS,
        ViewerGestureHintKind.MULTIPAGE_SCRUBBER,
        ViewerGestureHintKind.PAGING_OPTIONS,
    )
    orientation == ViewerOrientation.SEAMLESS -> listOf(
        ViewerGestureHintKind.SEAMLESS_CANVAS,
        ViewerGestureHintKind.PULL_DISMISS,
    )
    pageCount > 1 -> listOf(
        ViewerGestureHintKind.ZOOM_AND_QUICK_MENU,
        ViewerGestureHintKind.MULTIPAGE_SCRUBBER,
        ViewerGestureHintKind.PAGING_OPTIONS,
    )
    else -> listOf(
        ViewerGestureHintKind.ZOOM_AND_QUICK_MENU,
        ViewerGestureHintKind.PULL_DISMISS,
    )
}
