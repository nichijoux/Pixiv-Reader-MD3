package com.pixiv.reader.core.ui.component.layout

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabIndicatorScope
import androidx.compose.material3.TabRowDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.lerp
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.input.SelectionFeedback
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.TabletText
import com.pixiv.reader.shared.design.localizedString
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PagerTabs(
    state: PagerState,
    labels: List<UiStringId>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
) {
    if (labels.isEmpty()) return
    val current = state.currentPage.coerceIn(labels.indices)
    val tabs: @Composable () -> Unit = {
        labels.forEachIndexed { index, label ->
            SelectionFeedback(AppShapes.large) { feedback ->
                val interaction = remember { MutableInteractionSource() }
                Tab(
                    selected = current == index,
                    onClick = { onSelect(index) },
                    modifier = feedback,
                    interactionSource = interaction,
                    text = { TabletText(localizedString(label), modifier = Modifier.pressScale(interaction)) },
                )
            }
        }
    }
    // 只在布局阶段读取滚动进度，使用实际页签位置兼容不等宽的滚动榜单。
    val indicator: @Composable TabIndicatorScope.() -> Unit = {
        TabRowDefaults.PrimaryIndicator(
            width = Dp.Unspecified,
            modifier = Modifier.tabIndicatorLayout { measurable, constraints, positions ->
                val page = state.currentPage.coerceIn(positions.indices)
                val offset = state.currentPageOffsetFraction
                val from = positions[page]
                val to = positions.getOrNull(if (offset < 0) page - 1 else page + 1) ?: from
                val fraction = abs(offset)
                val width = lerp(from.contentWidth, to.contentWidth, fraction)
                val center = lerp(from.left + from.width / 2, to.left + to.width / 2, fraction)
                val pixels = width.roundToPx()
                val line = measurable.measure(constraints.copy(minWidth = pixels, maxWidth = pixels, minHeight = 0))
                // Material 3 滚动行会先把指示器槽居中到当前标签，避免再次叠加这段偏移。
                val inset = if (scrollable) (from.width.roundToPx() - constraints.maxWidth).coerceAtLeast(0) / 2 else 0
                layout(constraints.maxWidth, line.height) {
                    line.placeRelative((center - width / 2).roundToPx() - inset, 0)
                }
            },
        )
    }
    if (scrollable) {
        PrimaryScrollableTabRow(
            selectedTabIndex = current,
            modifier = modifier,
            edgePadding = Spacing.sm,
            containerColor = MaterialTheme.colorScheme.surface,
            indicator = indicator,
            tabs = tabs,
        )
    } else {
        PrimaryTabRow(
            selectedTabIndex = current,
            modifier = modifier,
            containerColor = MaterialTheme.colorScheme.surface,
            indicator = indicator,
            tabs = tabs,
        )
    }
}
