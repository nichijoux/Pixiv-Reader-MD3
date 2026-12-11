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
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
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
            Column(
                modifier = Modifier
                    .clip(AppShapes.cardLarge)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(SkeletonCoverHeights[index % SkeletonCoverHeights.size])
                        .clip(if (compactCard) AppShapes.cardLarge else AppShapes.cardLargeTop),
                    color = color,
                )
                if (!compactCard) {
                Column(modifier = Modifier.padding(Spacing.smPlus)) {
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(14.dp)
                            .clip(AppShapes.tiny),
                        color = color,
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .padding(top = Spacing.sm)
                            .fillMaxWidth(0.5f)
                            .height(12.dp)
                            .clip(AppShapes.tiny),
                        color = color,
                    )
                    Row(
                        modifier = Modifier.padding(top = Spacing.smPlus),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SkeletonBlock(
                            modifier = Modifier.size(Sizes.s20).clip(CircleShape),
                            color = color,
                        )
                        SkeletonBlock(
                            modifier = Modifier.padding(start = Spacing.xsPlus).width(80.dp).height(10.dp).clip(AppShapes.tiny),
                            color = color,
                        )
                    }
                }
                }
            }
        }
    }
}
