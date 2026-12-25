package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.config.AutoWallpaperInterval
import com.pixiv.reader.core.common.config.AutoWallpaperSource
import com.pixiv.reader.core.common.config.AutoWallpaperTarget
import com.pixiv.reader.core.common.config.FeedFilter
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WallpaperPoolTest {
    private val plan = WallpaperPlan(41, 1, AutoWallpaperSource.RECOMMENDED, AutoWallpaperTarget.HOME,
        AutoWallpaperInterval.HOURS_6, true, FeedFilter())

    @Test fun matchingNewImageBeatsRepeatedIdAndUrlAndOnlySafeEntriesCanRepeat() {
        val prior = WallpaperEntry(8, "a", 600, 800, 1, false, false, false)
        val fresh = prior.copy(id = 12, imageUrl = "b", width = 1200)
        val pool = listOf(prior, prior.copy(id = 9), fresh.copy(id = 4, tags = listOf(" Moon ")),
            fresh.copy(id = 5, muted = true), fresh.copy(id = 0))
        fun pick(entries: List<WallpaperEntry>) = chooseWallpaper(entries, true, false,
            emptySet(), emptySet(), 8, setOf("moon"))
        assertEquals(fresh, pick(pool + fresh))
        assertEquals(prior, pick(pool))
        assertNull(pick(pool.drop(2)))
    }

    @Test fun gatesMeteredAndUnsupportedBeforeFetchingAndOnlyFallsBackOnce() = runTest {
        val requests = mutableListOf<AutoWallpaperSource>()
        var writes = 0
        suspend fun rotate(automatic: Boolean, supported: Boolean) = plan.rotate(
            automatic, { plan.takeIf { supported } }, { false },
            pick = { source -> requests.add(source); 9.takeIf { source == AutoWallpaperSource.DAILY_RANKING } },
            apply = { _, valid -> if (valid()) { writes++; true } else false },
        )
        assertNull(rotate(true, true))
        assertNull(rotate(false, false))
        assertEquals(0, requests.size)
        assertEquals(9, rotate(false, true))
        assertEquals(listOf(plan.source, AutoWallpaperSource.DAILY_RANKING), requests)
        assertEquals(1, writes)
    }

    @Test fun sessionSwitchOrMeteringWhileDecodingStopsBeforeApplying() = runTest {
        for (case in 0..3) {
            var current: WallpaperPlan? = plan
            var unmetered = true
            val result = plan.rotate(true, { current }, { unmetered }, { 8 }) { _, valid ->
                when (case) {
                    0 -> current = plan.copy(generation = 3)
                    1 -> current = plan.copy(uid = 82)
                    2 -> unmetered = false
                    else -> current = null
                }
                if (valid()) error("late wallpaper")
                false
            }
            assertNull(result)
        }
    }

    @Test fun intervalsShareUnitsAndHandleClockRollback() {
        for (interval in AutoWallpaperInterval.entries) {
            val ms = interval.hours * 3_600_000L
            assertEquals(0L, interval.remainingMillis(0, 1))
            assertEquals(ms, interval.remainingMillis(100, 50))
            assertEquals(ms - 1, interval.remainingMillis(100, 101))
            assertEquals(0L, interval.remainingMillis(100, ms + 100))
        }
    }
}
