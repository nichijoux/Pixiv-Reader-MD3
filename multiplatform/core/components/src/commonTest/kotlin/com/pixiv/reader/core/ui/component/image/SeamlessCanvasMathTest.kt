package com.pixiv.reader.core.ui.component.image

import kotlin.test.Test
import kotlin.test.assertEquals

class SeamlessCanvasMathTest {
    @Test fun lateOrInvalidDimensionsNeverReplaceAnotherPageOrACompletedDecode() {
        val sizes = PageMeasurements()
        val first = ImagePageId(5, 0, "shared")
        val second = first.copy(index = 1)
        assertEquals(.75f, sizes.stripRatio(first, 0, 9, Float.NaN))
        assertEquals(2f, sizes.stripRatio(first, 1200, 600, .75f))
        sizes.record(first, 100, 500)
        sizes.record(first, 0, 2)
        sizes.record(second, 600, 300)
        assertEquals(.2f, sizes.stripRatio(first, 4, 1, 1f))
        assertEquals(2f, sizes.ratio(second, .5f, 1f))
        assertEquals(.75f, sizes.stripRatio(first.copy(source = "replacement"), 0, 0, .75f))
        assertEquals(1f, sizes.ratio(second.copy(work = 6), null, 1f))
    }


    @Test
    fun `混合分辨率页面分别采用各自真实比例而非统一 3比4`() {
        val wide = resolvePageAspectRatio(1920, 1080)
        val square = resolvePageAspectRatio(1000, 1000)
        val webtoon = resolvePageAspectRatio(800, 4000)

        assertEquals(16f / 9f, wide, 0.001f)
        assertEquals(1f, square, 0.001f)
        assertEquals(0.2f, webtoon, 0.001f)
    }

    @Test
    fun `未知尺寸页优先继承首图比例并做合理限幅`() {
        assertEquals(0.5f, resolveFallbackAspectRatio(1000, 2000), 0.001f)
        assertEquals(0.4f, resolveFallbackAspectRatio(100, 1000), 0.001f)
        assertEquals(SEAMLESS_FALLBACK_ASPECT_RATIO, resolveFallbackAspectRatio(0, 0), 0.001f)
    }

    @Test
    fun `边缘捏合放大保持焦点像素位置不变`() {
        val step = computePinchTransform(
            current = SeamlessCanvasTransform(scale = 1f, offsetX = 0f, offsetY = 0f),
            zoomChange = 2f,
            panX = 0f,
            panY = 0f,
            centroidX = 0f,
            centroidY = 500f,
            viewportW = 1000f,
            viewportH = 1000f,
        )
        assertEquals(2f, step.scale, 0.001f)
        assertEquals(500f, step.offsetX, 0.001f)
        assertEquals(0f, step.verticalScreenDelta, 0.001f)
    }

    @Test
    fun `放大状态下中部拖动按 1比1 透传给列表跨页滚动`() {
        var listScrolled = 0f
        val result = splitVerticalPan(
            currentOffsetY = 0f,
            dy = -120f,
            scale = 2f,
            maxOffsetY = 500f,
            dispatchListScroll = { delta ->
                listScrolled += delta
                delta
            },
        )
        assertEquals(60f, listScrolled, 0.001f)
        assertEquals(0f, result.offsetY, 0.001f)
        assertEquals(-120f, result.consumedScreenY, 0.001f)
    }

    @Test
    fun `列表触顶后剩余位移无缝滑入顶部溢出区`() {
        var listScrolled = 0f
        val result = splitVerticalPan(
            currentOffsetY = 0f,
            dy = 100f,
            scale = 2f,
            maxOffsetY = 500f,
            dispatchListScroll = { delta ->
                val consumed = delta.coerceAtLeast(-20f)
                listScrolled += consumed
                consumed
            },
        )
        assertEquals(-20f, listScrolled, 0.001f)
        assertEquals(60f, result.offsetY, 0.001f)
        assertEquals(100f, result.consumedScreenY, 0.001f)
    }

    @Test
    fun `从顶部溢出区反向拖动先归零再继续滚动列表`() {
        var listScrolled = 0f
        val result = splitVerticalPan(
            currentOffsetY = 200f,
            dy = -300f,
            scale = 2f,
            maxOffsetY = 500f,
            dispatchListScroll = { delta ->
                listScrolled += delta
                delta
            },
        )
        assertEquals(50f, listScrolled, 0.001f)
        assertEquals(0f, result.offsetY, 0.001f)
        assertEquals(-300f, result.consumedScreenY, 0.001f)
    }

    @Test
    fun `已放大时双击目标直接归位 1x`() {
        val target = computeDoubleTapTarget(
            current = SeamlessCanvasTransform(scale = 2.5f, offsetX = 120f, offsetY = 180f),
            tapX = 300f,
            tapY = 400f,
            viewportW = 1000f,
            viewportH = 1000f,
        )
        assertEquals(1f, target.scale, 0.001f)
        assertEquals(0f, target.offsetX, 0.001f)
        assertEquals(-180f, target.verticalScreenDelta, 0.001f)
    }
}
