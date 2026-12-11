package com.pixiv.reader.core.common.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IllustDisplayConfigTest {

    @Test
    fun resolvedColumns_returnsNullForAutoOrInvalidValues() {
        val auto = IllustDisplayConfig(portraitColumns = 0, landscapeColumns = 0)
        assertNull(auto.resolvedColumns(isLandscape = false))
        assertNull(auto.resolvedColumns(isLandscape = true))

        val invalid = IllustDisplayConfig(portraitColumns = 1, landscapeColumns = 99)
        assertNull(invalid.resolvedColumns(isLandscape = false))
        assertNull(invalid.resolvedColumns(isLandscape = true))
    }

    @Test
    fun resolvedColumns_respectsOrientation() {
        val config = IllustDisplayConfig(portraitColumns = 3, landscapeColumns = 5)
        assertEquals(3, config.resolvedColumns(isLandscape = false))
        assertEquals(5, config.resolvedColumns(isLandscape = true))
    }

    @Test
    fun shouldUseOriginalDetail_followsQualityAndNetwork() {
        assertFalse(
            IllustDisplayConfig(detailQuality = DetailImageQuality.LARGE, isUnmeteredNetwork = true)
                .shouldUseOriginalDetail(),
        )
        assertTrue(
            IllustDisplayConfig(detailQuality = DetailImageQuality.ORIGINAL, isUnmeteredNetwork = false)
                .shouldUseOriginalDetail(),
        )
        assertFalse(
            IllustDisplayConfig(detailQuality = DetailImageQuality.ORIGINAL_WIFI, isUnmeteredNetwork = false)
                .shouldUseOriginalDetail(),
        )
        assertTrue(
            IllustDisplayConfig(detailQuality = DetailImageQuality.ORIGINAL_WIFI, isUnmeteredNetwork = true)
                .shouldUseOriginalDetail(),
        )
    }

    @Test
    fun imageCacheLimit_mapsValuesAndFallsBack() {
        assertEquals(256L * 1024 * 1024, ImageCacheLimit.from(0).bytes)
        assertEquals(512L * 1024 * 1024, ImageCacheLimit.from(1).bytes)
        assertEquals(1024L * 1024 * 1024, ImageCacheLimit.from(2).bytes)
        assertEquals(2048L * 1024 * 1024, ImageCacheLimit.from(3).bytes)
        assertEquals(ImageCacheLimit.MB_256, ImageCacheLimit.from(-1))
    }
}
