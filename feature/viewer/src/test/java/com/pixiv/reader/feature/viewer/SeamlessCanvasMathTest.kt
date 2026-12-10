package com.pixiv.reader.feature.viewer

import com.pixiv.reader.core.network.model.IllustPageInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class SeamlessCanvasMathTest {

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
        val portraitPages = listOf(
            IllustPageInfo("a", "oa", width = 1000, height = 2000),
            IllustPageInfo("b", "ob", width = 0, height = 0),
        )
        assertEquals(0.5f, resolveFallbackAspectRatio(portraitPages), 0.001f)

        val ultraTallPages = listOf(
            IllustPageInfo("a", "oa", width = 100, height = 1000),
        )
        assertEquals(0.4f, resolveFallbackAspectRatio(ultraTallPages), 0.001f)

        val unknownPages = listOf(IllustPageInfo("a", "oa", width = 0, height = 0))
        assertEquals(SEAMLESS_FALLBACK_ASPECT_RATIO, resolveFallbackAspectRatio(unknownPages), 0.001f)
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
        // 左边缘 centroidX=0 放大 2 倍后 offsetX 应为 +500，使左边缘继续贴在 x=0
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
        // 向上推 120 屏幕像素 @ 2x -> 列表向下滚 +60 未缩放像素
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
                // 仅剩 20 未缩放像素可向上滚（对应 40 屏幕像素）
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
        // 先消耗 200 回到 0，剩余 -100 @ 2x -> 列表滚动 +50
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
