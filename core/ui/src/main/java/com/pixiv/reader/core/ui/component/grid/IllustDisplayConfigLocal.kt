package com.pixiv.reader.core.ui.component.grid

import android.content.res.Configuration
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.config.IllustDisplayConfig
import com.pixiv.reader.core.common.config.ThumbImageQuality

val LocalIllustDisplayConfig = compositionLocalOf { IllustDisplayConfig() }

/** 切换纯图紧凑卡片偏好的宿主回调（由 MainActivity 注入并持久化）。 */
val LocalOnCompactCardChange = staticCompositionLocalOf<((Boolean) -> Unit)?> { null }

@Composable
fun rememberWaterfallGridCells(defaultMinColumnWidth: Dp): StaggeredGridCells {
    val config = LocalIllustDisplayConfig.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp > configuration.screenHeightDp
    val fixedColumns = config.resolvedColumns(isLandscape)
    return remember(fixedColumns, defaultMinColumnWidth) {
        if (fixedColumns != null) {
            StaggeredGridCells.Fixed(fixedColumns)
        } else {
            StaggeredGridCells.Adaptive(defaultMinColumnWidth)
        }
    }
}

fun Illust.cardCoverUrl(quality: ThumbImageQuality): String? = when (quality) {
    ThumbImageQuality.LARGE -> image_urls?.large ?: image_urls?.medium ?: image_urls?.square_medium
    ThumbImageQuality.MEDIUM -> image_urls?.medium ?: image_urls?.square_medium
}
