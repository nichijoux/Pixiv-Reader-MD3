package com.pixiv.reader.core.ui.component.layout

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class NavBarSliderMathTest {

    @Test
    fun `navBarPointerToIndex 将每项中点精确映射到整数索引`() {
        assertEquals(0f, navBarPointerToIndex(positionPx = 50f, itemSizePx = 100f), 1e-4f)
        assertEquals(1f, navBarPointerToIndex(positionPx = 150f, itemSizePx = 100f), 1e-4f)
        assertEquals(2.5f, navBarPointerToIndex(positionPx = 300f, itemSizePx = 100f), 1e-4f)
        assertEquals(-0.5f, navBarPointerToIndex(positionPx = 0f, itemSizePx = 100f), 1e-4f)
        assertEquals(0f, navBarPointerToIndex(positionPx = 50f, itemSizePx = 0f), 1e-4f)
    }

    @Test
    fun `applyNavBarRubberBand 范围内线性跟手且越界渐进阻尼`() {
        assertEquals(0f, applyNavBarRubberBand(0f, maxIndex = 4), 1e-4f)
        assertEquals(1.43f, applyNavBarRubberBand(1.43f, maxIndex = 4), 1e-4f)
        assertEquals(4f, applyNavBarRubberBand(4f, maxIndex = 4), 1e-4f)

        val leftSmall = applyNavBarRubberBand(-0.2f, maxIndex = 4, maxOverscroll = 0.14f)
        val leftLarge = applyNavBarRubberBand(-2.0f, maxIndex = 4, maxOverscroll = 0.14f)
        assertTrue(leftSmall < 0f && leftSmall > -0.14f)
        assertTrue(leftLarge < leftSmall && leftLarge > -0.14f)

        val rightSmall = applyNavBarRubberBand(4.2f, maxIndex = 4, maxOverscroll = 0.14f)
        val rightLarge = applyNavBarRubberBand(6.0f, maxIndex = 4, maxOverscroll = 0.14f)
        assertTrue(rightSmall > 4f && rightSmall < 4.14f)
        assertTrue(rightLarge > rightSmall && rightLarge < 4.14f)

        assertEquals(0f, applyNavBarRubberBand(1.5f, maxIndex = 0), 1e-4f)
    }

    @Test
    fun `resolveNavBarSnapIndex 慢拖就近吸附且快甩按方向切项不跳格`() {
        // 半途停住慢松手：按最近整数吸附
        assertEquals(1, resolveNavBarSnapIndex(currentIndex = 1.4f, velocityItemsPerSec = 0f, itemCount = 5))
        assertEquals(2, resolveNavBarSnapIndex(currentIndex = 1.6f, velocityItemsPerSec = 0f, itemCount = 5))

        // 右甩：跨入下一格且不会在接近目标格时误跳两格
        assertEquals(2, resolveNavBarSnapIndex(currentIndex = 1.0f, velocityItemsPerSec = 3.0f, itemCount = 5))
        assertEquals(2, resolveNavBarSnapIndex(currentIndex = 1.15f, velocityItemsPerSec = 3.0f, itemCount = 5))
        assertEquals(2, resolveNavBarSnapIndex(currentIndex = 1.95f, velocityItemsPerSec = 3.0f, itemCount = 5))
        assertEquals(4, resolveNavBarSnapIndex(currentIndex = 4.1f, velocityItemsPerSec = 5.0f, itemCount = 5))

        // 左甩：退回上一格且不会在接近目标格时误跳两格
        assertEquals(1, resolveNavBarSnapIndex(currentIndex = 2.0f, velocityItemsPerSec = -3.0f, itemCount = 5))
        assertEquals(1, resolveNavBarSnapIndex(currentIndex = 1.85f, velocityItemsPerSec = -3.0f, itemCount = 5))
        assertEquals(1, resolveNavBarSnapIndex(currentIndex = 1.05f, velocityItemsPerSec = -3.0f, itemCount = 5))
        assertEquals(0, resolveNavBarSnapIndex(currentIndex = -0.1f, velocityItemsPerSec = -5.0f, itemCount = 5))

        assertEquals(-1, resolveNavBarSnapIndex(currentIndex = 0f, velocityItemsPerSec = 0f, itemCount = 0))
        assertEquals(0, resolveNavBarSnapIndex(currentIndex = 0.4f, velocityItemsPerSec = 5f, itemCount = 1))
    }

    @Test
    fun `interpolateNavIndicatorColor 在相邻项之间连续插值并在边界钳制`() {
        val colors = listOf(
            Color(1f, 0f, 0f, 1f),
            Color(0f, 1f, 0f, 1f),
            Color(0f, 0f, 1f, 1f),
        )
        assertEquals(Color.Transparent, interpolateNavIndicatorColor(0.5f, emptyList()))
        assertEquals(colors[0], interpolateNavIndicatorColor(-0.5f, colors))
        assertEquals(colors[0], interpolateNavIndicatorColor(0f, colors))
        assertEquals(colors[1], interpolateNavIndicatorColor(1f, colors))
        assertEquals(colors[2], interpolateNavIndicatorColor(2f, colors))
        assertEquals(colors[2], interpolateNavIndicatorColor(3.2f, colors))

        val mid = interpolateNavIndicatorColor(0.5f, colors)
        assertEquals(lerp(colors[0], colors[1], 0.5f), mid)
    }
}
