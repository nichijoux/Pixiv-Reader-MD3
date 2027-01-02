package com.pixiv.reader.core.common.media

import org.junit.Assert.assertEquals
import org.junit.Test

class WallpaperBitmapTest {
    @Test fun preserveTheTargetUnlessTheDecodedImageExceedsThePixelBudget() {
        assertEquals(1, wallpaperSample(1920, 1080, 1080, 1920))
        assertEquals(2, wallpaperSample(4000, 3000, 1600, 1200))
        assertEquals(4, wallpaperSample(16000, 8000, 3840, 2160))
        assertEquals(2, wallpaperSample(16_000_000, 1, 1920, 1080))
        assertEquals(2, wallpaperSample(1, 16_000_000, 1080, 1920))
        assertEquals(256, wallpaperSample(Int.MAX_VALUE, 3, 1920, 1080))
    }
}
