package com.pixiv.reader.core.ui.component.input

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.theme.AppShapes
import kotlin.math.abs
import com.pixiv.reader.shared.design.localizedString as stringResource

private val PillTrackHeight = 40.dp

/** 视觉轨道 40dp，但触控热区保持 M3 最小 48dp。 */
private val PillTouchTargetHeight = 48.dp

private val PillEdgeThickness = 4.dp

/**
 * 胶囊分段选择器（全 App 统一分段实现，不依赖 M3 SegmentedButton）。
 * [selected] 不在 [options] 内时不渲染滑块；布局按等宽 LTR 切分。
 */
@Composable
fun <T> PillSegmentedRow(
    options: List<Pair<T, UiStringId>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    pagerState: PagerState? = null,
    optionEnabled: (T) -> Boolean = { true },
) {
    if (options.isEmpty()) return

    val haptic = rememberHapticCue()
    val colorScheme = MaterialTheme.colorScheme
    // 按 surface 亮度判定明暗，保证动态取色（dynamicColor=true）下同样成立
    val dark = colorScheme.surface.luminance() < 0.5f
    val trackColor = if (dark) colorScheme.surfaceContainerLow else colorScheme.surfaceContainerHigh
    val thumbColor = if (dark) colorScheme.surfaceContainerHighest else colorScheme.surface
    val selectedIndex = options.indexOfFirst { it.first == selected }
    var showFocus by remember { mutableStateOf(true) }
    // 分页本身已在滚动，不能等 currentPage 变更后再启动一次滑块动画。
    val position = when {
        selectedIndex < 0 -> null
        pagerState != null -> remember(pagerState) {
            derivedStateOf { pagerState.currentPage + pagerState.currentPageOffsetFraction }
        }
        else -> animateFloatAsState(
            targetValue = selectedIndex.toFloat(),
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "pillThumbPosition",
        )
    }
    val last = options.lastIndex.toFloat()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(PillTouchTargetHeight),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(PillTrackHeight)
                .align(Alignment.CenterStart)
                .clip(AppShapes.pill)
                .background(trackColor),
        )
        val thumbWidth = (maxWidth - PillEdgeThickness * 2) / options.size
        if (position != null) {
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (PillEdgeThickness + thumbWidth * position.value.coerceIn(0f, last)).roundToPx(),
                            ((PillTouchTargetHeight - PillTrackHeight) / 2 + PillEdgeThickness).roundToPx(),
                        )
                    }
                    .width(thumbWidth)
                    .height(PillTrackHeight - PillEdgeThickness * 2)
                    .clip(AppShapes.pill)
                    // MD3 用 tonal 层级区分表面：滑块已取反一级容器色，不叠投影
                    .background(thumbColor),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { if (!it.hasFocus) showFocus = true }
                .focusGroup()
                .selectionInput { showFocus = it },
        ) {
            options.forEachIndexed { index, (value, labelRes) ->
                val enabled = optionEnabled(value)
                val isSelected = value == selected
                val emphasis by remember(position, index, last) {
                    derivedStateOf {
                        if (position == null) 0f else (1f - abs(position.value.coerceIn(0f, last) - index)).coerceAtLeast(0f)
                    }
                }
                val bold by remember(position, index, last) { derivedStateOf { emphasis > 0.5f } }
                val interactionSource = remember { MutableInteractionSource() }
                val focused by interactionSource.collectIsFocusedAsState()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = isSelected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            interactionSource = interactionSource,
                            indication = null,
                        ) {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onSelect(value)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (enabled && showFocus && focused) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(PillTrackHeight)
                                .border(2.dp, colorScheme.primary, AppShapes.pill),
                        )
                    }
                    SegmentedButtonLabel(
                        text = stringResource(labelRes),
                        modifier = Modifier.pressScale(interactionSource),
                        colorProducer = ColorProducer {
                            if (enabled) lerp(colorScheme.onSurfaceVariant, colorScheme.primary, emphasis)
                            else colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        },
                        fontWeight = if (bold) FontWeight.Medium else null,
                    )
                }
            }
        }
    }
}
