package com.pixiv.reader.core.ranking.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
import com.pixiv.reader.core.ui.component.feedback.skeletonPulseColor
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing

/**
 * 仿排行榜入口 banner 的骨架：位置/尺寸与真实入口一致，保证首载阶段入口区域不「消失」。
 */
@Composable
fun RankingBannerSkeleton(modifier: Modifier = Modifier) {
    val color = skeletonPulseColor(label = "rankingBannerSkeleton")
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.mdPlus, vertical = Spacing.xsPlus),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.mdPlus),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.mdPlus),
        ) {
            SkeletonBlock(Modifier.size(Sizes.s48), color, AppShapes.circle)
            Column(modifier = Modifier.weight(1f)) {
                SkeletonBlock(Modifier.fillMaxWidth(0.45f).height(16.dp), color, AppShapes.small)
                SkeletonBlock(
                    Modifier.padding(top = Spacing.xsPlus).fillMaxWidth(0.3f).height(12.dp),
                    color, AppShapes.small,
                )
            }
            SkeletonBlock(
                modifier = Modifier.size(Sizes.s20),
                color = color,
            )
        }
    }
}
