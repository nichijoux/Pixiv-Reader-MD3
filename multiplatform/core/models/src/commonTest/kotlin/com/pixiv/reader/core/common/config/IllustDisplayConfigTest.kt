package com.pixiv.reader.core.common.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IllustDisplayConfigTest {
    @Test fun oldAndExplicitAutomaticColumnsRemainDifferentOnRotation() {
        val legacy = IllustDisplayConfig.fromPreferences(null, 5, false, 9, -1, true)
        val auto = IllustDisplayConfig.fromPreferences(0, 5, false, 9, -1, true)
        assertEquals(5, legacy.resolvedColumns(false))
        assertNull(auto.resolvedColumns(false))
        assertEquals(5, auto.resolvedColumns(true))
        assertEquals(IllustDisplayConfig(landscapeColumns = 5), auto)
        assertEquals(IllustDisplayConfig(), IllustDisplayConfig.fromPreferences(1, 7, false, -1, 3, true))
    }

    @Test fun aManualViewerSelectionSurvivesNetworkChangesButDoesNotChangePreferences() {
        val saved = IllustDisplayConfig.fromPreferences(2, 5, true, 1, 1, false)
        for (wifi in listOf(false, true, false)) {
            val active = saved.copy(isUnmeteredNetwork = wifi)
            assertEquals(wifi, active.shouldUseOriginalDetail())
            assertFalse(active.shouldUseOriginalDetail(manual = false))
            assertTrue(active.shouldUseOriginalDetail(manual = true))
            assertTrue(active.compactCard)
            assertFalse(active.doubleTapBookmark)
        }
        assertEquals(DetailImageQuality.ORIGINAL_WIFI, saved.detailQuality)
    }

    @Test fun missingQualityFallsBackOnlyWithinTheCurrentPage() {
        assertEquals("large", detailImage("large", "full", false))
        assertEquals("full", detailImage("large", "full", true))
        assertEquals("large", detailImage("large", "\t", true))
        assertEquals("full", detailImage(" ", "full", false))
        assertNull(detailImage("", "  ", true))
    }

    @Test fun changingThumbnailsDoesNotChangeTheIntrinsicRatio() {
        assertEquals("medium", ThumbImageQuality.MEDIUM.chooseCover("medium", "large"))
        assertEquals("large", ThumbImageQuality.LARGE.chooseCover("medium", "large"))
        assertEquals("medium", ThumbImageQuality.LARGE.chooseCover("medium", " "))
        assertEquals("large", ThumbImageQuality.MEDIUM.chooseCover(null, "large"))
        assertNull(ThumbImageQuality.LARGE.chooseCover("", null))
        assertEquals(0.75f, coverAspectRatio(720, 960))
        assertEquals(0.75f, coverAspectRatio(1440, 1920))
        assertNull(coverAspectRatio(0, 100))
        assertNull(coverAspectRatio(100, -1))
    }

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
