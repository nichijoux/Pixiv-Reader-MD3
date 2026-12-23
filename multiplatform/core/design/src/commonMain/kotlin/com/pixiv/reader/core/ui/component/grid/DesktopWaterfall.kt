package com.pixiv.reader.core.ui.component.grid

import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import com.pixiv.reader.core.common.config.IllustDisplayConfig

val LocalIllustDisplayConfig = compositionLocalOf { IllustDisplayConfig() }
val LocalOnCompactCardChange = staticCompositionLocalOf<((Boolean) -> Unit)?> { null }

@Composable
fun rememberWaterfallGridCells(defaultMinColumnWidth: Dp): StaggeredGridCells {
    val size = LocalWindowInfo.current.containerSize
    val fixed = LocalIllustDisplayConfig.current.resolvedColumns(size.width > size.height)
    return remember(fixed, defaultMinColumnWidth) {
        if (fixed == null) StaggeredGridCells.Adaptive(defaultMinColumnWidth) else StaggeredGridCells.Fixed(fixed)
    }
}

@Composable
fun Modifier.waterfallGestures(enabled: Boolean): Modifier = pinchToToggleCompactCard(enabled)
