package com.pixiv.reader.core.ui.component.grid

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
import com.pixiv.reader.core.ui.component.feedback.SkeletonLine
import com.pixiv.reader.core.ui.component.feedback.skeletonPulseColor
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes

private val SkeletonCoverHeights = listOf(150.dp, 120.dp, 180.dp, 140.dp, 130.dp, 160.dp)

@Composable
fun IllustWaterfallSkeleton(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(start = Spacing.md, end = Spacing.md, top = Spacing.sm, bottom = 96.dp),
    minColumnWidth: Dp = 160.dp,
    header: (@Composable () -> Unit)? = null,
) {
    val color = skeletonPulseColor(label = "illustFeedSkeleton")
    val compactCard = LocalIllustDisplayConfig.current.compactCard
    LazyVerticalStaggeredGrid(
        columns = rememberWaterfallGridCells(minColumnWidth),
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalItemSpacing = Spacing.sm,
    ) {
        if (header != null) {
            item(span = StaggeredGridItemSpan.FullLine, key = "skeleton_header") {
                header()
            }
        }
        items(count = 8) { index ->
            IllustCardSkeleton(
                color, SkeletonCoverHeights[index % SkeletonCoverHeights.size], compactCard,
                titleWidth = 0.7f, subtitleWidth = 0.5f,
            )
        }
    }
}

@Composable
fun IllustCardSkeleton(
    color: () -> Color, coverHeight: Dp, compact: Boolean, titleWidth: Float, subtitleWidth: Float,
) {
    Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainer, AppShapes.cardLarge)) {
        SkeletonBlock(
            Modifier.fillMaxWidth().height(coverHeight), color,
            if (compact) AppShapes.cardLarge else AppShapes.cardLargeTop,
        )
        if (!compact) {
            Column(modifier = Modifier.padding(Spacing.smPlus)) {
                SkeletonLine(Modifier.fillMaxWidth(titleWidth), color, 14.dp)
                SkeletonLine(Modifier.padding(top = Spacing.sm).fillMaxWidth(subtitleWidth), color)
                Row(
                    modifier = Modifier.padding(top = Spacing.smPlus),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SkeletonBlock(Modifier.size(Sizes.s20), color, AppShapes.circle)
                    SkeletonLine(Modifier.padding(start = Spacing.xsPlus).width(80.dp), color, 10.dp)
                }
            }
        }
    }
}
