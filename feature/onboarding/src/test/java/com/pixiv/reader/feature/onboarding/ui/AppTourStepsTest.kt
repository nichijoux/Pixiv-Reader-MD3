package com.pixiv.reader.feature.onboarding.ui

import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppTourStepsTest {

    @Test
    fun phoneStepsCoverSixCoreEntriesWithoutDuplicates() {
        val steps = tourStepsFor(useRail = false)
        assertEquals(6, steps.size)
        assertEquals(steps.size, steps.map { it.target }.distinct().size)
        assertFalse(steps.any { it.target == AppTourTarget.NAV_RAIL_TOGGLE })
        assertEquals(AppTourTarget.HOME_SEARCH, steps[0].target)
        assertEquals(AppTourTarget.HOME_FEED_CHIPS, steps[1].target)
        assertEquals(AppTourTarget.TAB_HOME, steps[2].target)
        assertEquals(AppTourTarget.TAB_MANGA, steps[3].target)
        assertEquals(AppTourTarget.TAB_NOVEL, steps[4].target)
        assertEquals(AppTourTarget.TAB_ME, steps[5].target)

        assertEquals(TOUR_TAB_MANGA, steps[3].requiredTab)
        assertEquals(TOUR_TAB_NOVEL, steps[4].requiredTab)
        assertTrue(steps.all { it.highlightRes.size in 2..3 })
    }

    @Test
    fun dockedTabletStepsReplaceHomeNavStepWithRailToggle() {
        val steps = tourStepsFor(useRail = true)
        assertEquals(6, steps.size)
        assertEquals(steps.size, steps.map { it.target }.distinct().size)
        assertTrue(steps.any { it.target == AppTourTarget.NAV_RAIL_TOGGLE })
        assertFalse(steps.any { it.target == AppTourTarget.TAB_HOME })
        assertEquals(AppTourTarget.NAV_RAIL_TOGGLE, steps[2].target)
        assertEquals(AppTourTarget.TAB_MANGA, steps[3].target)
        assertEquals(AppTourTarget.TAB_NOVEL, steps[4].target)
        assertTrue(steps.all { it.highlightRes.size in 2..3 })
    }

    @Test
    fun floatingRailHighlightsHomeWithoutShowingTheToggleOrPhoneGesture() {
        val floating = tourStepsFor(useRail = true, style = BottomNavBarStyle.FLOATING_CAPSULE)
        val docked = tourStepsFor(useRail = true)
        val phone = tourStepsFor(useRail = false, style = BottomNavBarStyle.FLOATING_CAPSULE)
        assertEquals(phone.map { it.target }, floating.map { it.target })
        assertEquals(2, resolveTourStepIndex(floating, AppTourTarget.NAV_RAIL_TOGGLE))
        assertEquals(phone[2].requiredTab, floating[2].requiredTab)
        assertNotEquals(phone[2].descRes, floating[2].descRes)
        assertNotEquals(docked[2].descRes, floating[2].descRes)
        assertFalse(docked[2].highlightRes.first() in floating[2].highlightRes)
    }

    @Test
    fun detailTourStepsStayCompactAndIndependentOfOptionalWatchlistButton() {
        val illustSteps = illustDetailTourSteps()
        assertEquals(3, illustSteps.size)
        assertEquals(AppTourTarget.ILLUST_ACTION_FULLSCREEN, illustSteps[0].target)
        assertEquals(AppTourTarget.ILLUST_ACTION_BOOKMARK, illustSteps[1].target)
        assertEquals(AppTourTarget.ILLUST_ACTION_DOWNLOAD, illustSteps[2].target)
        assertTrue(illustSteps.all { it.zone == TourAnchorZone.BOTTOM_BAR })
        assertTrue(illustSteps.all { it.highlightRes.size in 2..3 })

        val novelSteps = novelDetailTourSteps()
        assertEquals(3, novelSteps.size)
        assertEquals(AppTourTarget.NOVEL_DETAIL_AUTHOR, novelSteps[0].target)
        assertEquals(TourAnchorZone.TOP_BAR, novelSteps[0].zone)
        assertEquals(AppTourTarget.NOVEL_DETAIL_BOOKMARK, novelSteps[1].target)
        assertEquals(AppTourTarget.NOVEL_DETAIL_DOWNLOAD, novelSteps[2].target)
        assertFalse(novelSteps.any { it.target == AppTourTarget.NOVEL_DETAIL_WATCHLIST })
        assertTrue(novelSteps.drop(1).all { it.zone == TourAnchorZone.BOTTOM_BAR })
        assertTrue(novelSteps.all { it.highlightRes.size in 2..3 })
    }

    @Test
    fun resolveStepIndexPreservesAndMirrorsTargetAcrossLayoutSwitch() {
        val phoneSteps = tourStepsFor(useRail = false)
        val tabletSteps = tourStepsFor(useRail = true)

        assertEquals(3, resolveTourStepIndex(tabletSteps, AppTourTarget.TAB_MANGA))
        assertEquals(4, resolveTourStepIndex(phoneSteps, AppTourTarget.TAB_NOVEL))
        assertEquals(2, resolveTourStepIndex(phoneSteps, AppTourTarget.NAV_RAIL_TOGGLE))
        assertEquals(2, resolveTourStepIndex(tabletSteps, AppTourTarget.TAB_HOME))
        assertEquals(0, resolveTourStepIndex(tabletSteps, null))
    }
}
