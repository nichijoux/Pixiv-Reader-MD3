package com.pixiv.reader.core.ui.component.detail

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IllustPageLoadingStateTest {

    @Test
    fun `Hero 占位态不显示加载符`() {
        assertFalse(
            shouldShowPageLoadingIndicator(
                placeholderOnly = true,
                isPageImageLoading = true,
                hasVisiblePreview = true,
                isUgoiraLoading = false,
            ),
        )
    }

    @Test
    fun `Hero 进入后已有预览图时大图静默升级不显示加载符`() {
        assertFalse(
            shouldShowPageLoadingIndicator(
                placeholderOnly = false,
                isPageImageLoading = true,
                hasVisiblePreview = true,
                isUgoiraLoading = false,
            ),
        )
    }

    @Test
    fun `无预览图的冷加载与多P翻页加载期显示加载符`() {
        assertTrue(
            shouldShowPageLoadingIndicator(
                placeholderOnly = false,
                isPageImageLoading = true,
                hasVisiblePreview = false,
                isUgoiraLoading = false,
            ),
        )
    }

    @Test
    fun `大图加载完成或动图自有进度层时不显示重复加载符`() {
        assertFalse(
            shouldShowPageLoadingIndicator(
                placeholderOnly = false,
                isPageImageLoading = false,
                hasVisiblePreview = false,
                isUgoiraLoading = false,
            ),
        )
        assertFalse(
            shouldShowPageLoadingIndicator(
                placeholderOnly = false,
                isPageImageLoading = true,
                hasVisiblePreview = false,
                isUgoiraLoading = true,
            ),
        )
    }
}
