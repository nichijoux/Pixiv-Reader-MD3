package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.detail.DetailPreviewText
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
import com.pixiv.reader.core.ui.component.feedback.SkeletonLine
import com.pixiv.reader.core.ui.component.feedback.SkeletonTagRow
import com.pixiv.reader.core.ui.component.feedback.skeletonPulseColor
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing

// 深链加载没有封面种子。信息区与实际内容共用限宽，首图高度按同一个窗口分界确定。
@Composable
fun NovelDetailSkeleton(modifier: Modifier = Modifier, useTabletLayout: Boolean = false) {
    val color = skeletonPulseColor(label = "novelDetailSkeleton")
    Column(modifier = modifier.fillMaxSize()) {
        SkeletonBlock(Modifier.fillMaxWidth().height(novelBannerHeight(useTabletLayout)), color, AppShapes.cardLarge)
        AdaptiveContentBox { NovelInfoSkeleton(color = color) }
    }
}

@Composable
fun NovelInfoSkeleton(
    modifier: Modifier = Modifier, title: String? = null, author: String? = null,
    color: () -> Color = skeletonPulseColor(label = "novelInfoSkeleton"),
) {
    Column(modifier = modifier.fillMaxWidth().padding(Spacing.lg)) {
        DetailPreviewText(title, author) {
            SkeletonLine(Modifier.fillMaxWidth(0.9f), color, 18.dp)
            SkeletonLine(Modifier.padding(top = Spacing.sm).fillMaxWidth(0.6f), color, 18.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(Modifier.size(Sizes.s36), color, AppShapes.circle)
                SkeletonLine(Modifier.padding(start = Spacing.smPlus).width(120.dp), color)
                Box(Modifier.weight(1f))
                SkeletonBlock(Modifier.width(72.dp).height(28.dp), color, AppShapes.pill)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            repeat(3) {
                SkeletonBlock(Modifier.weight(1f).height(36.dp), color, AppShapes.small)
            }
        }
        SkeletonTagRow(color, count = 4)
        SkeletonLine(Modifier.padding(top = Spacing.mdPlus).fillMaxWidth(), color)
        SkeletonLine(Modifier.padding(top = Spacing.sm).fillMaxWidth(), color)
        SkeletonLine(Modifier.padding(top = Spacing.sm).fillMaxWidth(0.7f), color)
    }
}
