package com.pixiv.reader.feature.comic.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
import com.pixiv.reader.core.ui.component.feedback.SkeletonLine
import com.pixiv.reader.core.ui.component.feedback.skeletonPulseColor
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing

/** 与真实列表一致的自适应列宽，避免平板加载完列数跳变。 */
private val SKELETON_MIN_COLUMN_WIDTH = 112.dp

private const val SKELETON_CARD_COUNT = 9

/** 必须与 [ComicWorkCard] 的 CARD_COVER_RATIO 一致。 */
private const val SKELETON_COVER_RATIO = 0.71f

/** 两页签共用；只替换加载态渲染，不参与加载判定。 */
@Composable
internal fun ComicHomeSkeleton(
    showRankingHeader: Boolean,
    modifier: Modifier = Modifier,
) {
    val color = skeletonPulseColor(label = "comicHomeSkeleton")
    LazyVerticalGrid(
        columns = GridCells.Adaptive(SKELETON_MIN_COLUMN_WIDTH),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (showRankingHeader) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "comic_skeleton_modes") {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    repeat(2) {
                        SkeletonBlock(Modifier.width(76.dp).height(32.dp), color, AppShapes.pill)
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "comic_skeleton_labels") {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    repeat(4) {
                        SkeletonBlock(Modifier.width(64.dp).height(32.dp), color, AppShapes.pill)
                    }
                }
            }
        } else {
            // 2:1 与真实 banner 行一致。
            item(span = { GridItemSpan(maxLineSpan) }, key = "comic_skeleton_banner") {
                SkeletonBlock(Modifier.fillMaxWidth().aspectRatio(2f), color, AppShapes.cardLarge)
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "comic_skeleton_section_title") {
                SkeletonLine(Modifier.padding(top = Spacing.sm).width(120.dp), color, 18.dp)
            }
        }
        items(count = SKELETON_CARD_COUNT) {
            Column {
                SkeletonBlock(Modifier.fillMaxWidth().aspectRatio(SKELETON_COVER_RATIO), color, AppShapes.card)
                SkeletonLine(Modifier.padding(top = Spacing.sm).fillMaxWidth(0.85f), color)
                SkeletonLine(Modifier.padding(top = Spacing.xxs).fillMaxWidth(0.6f), color, 10.dp)
            }
        }
    }
}
