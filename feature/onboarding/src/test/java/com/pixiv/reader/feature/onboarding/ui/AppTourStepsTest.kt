package com.pixiv.reader.feature.onboarding.ui

import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppTourStepsTest {

    @Test
    fun phoneStepsIncludeHomeWorksAndNovelInPageTargets() {
        val steps = tourStepsFor(useRail = false)
        assertEquals(12, steps.size)
        assertFalse(steps.any { it.target == AppTourTarget.NAV_RAIL_TOGGLE })
        assertTrue(steps.any { it.target == AppTourTarget.HOME_FEED_CHIPS })
        assertTrue(steps.any { it.target == AppTourTarget.TAB_HOME })
        assertEquals(AppTourTarget.HOME_SEARCH, steps.first().target)
        assertEquals(AppTourTarget.TAB_HOME, steps[3].target)
        assertEquals(AppTourTarget.TAB_MANGA, steps[4].target)
        assertEquals(AppTourTarget.MANGA_TYPE_SWITCHER, steps[5].target)
        assertEquals(AppTourTarget.MANGA_RANKING, steps[6].target)
        assertEquals(AppTourTarget.TAB_NOVEL, steps[7].target)
        assertEquals(AppTourTarget.NOVEL_TABS, steps[8].target)
        assertEquals(AppTourTarget.NOVEL_RANKING, steps[9].target)
        assertEquals(AppTourTarget.TAB_ME, steps.last().target)

        assertEquals(TOUR_TAB_MANGA, steps[4].requiredTab)
        assertEquals(TOUR_TAB_MANGA, steps[5].requiredTab)
        assertEquals(TOUR_TAB_MANGA, steps[6].requiredTab)
        assertEquals(TOUR_TAB_NOVEL, steps[7].requiredTab)
        assertEquals(TOUR_TAB_NOVEL, steps[8].requiredTab)
        assertEquals(TOUR_TAB_NOVEL, steps[9].requiredTab)
        assertTrue(steps.all { it.highlightRes.isNotEmpty() })
    }

    @Test
    fun tabletStepsReplaceHomeNavStepWithRailToggle() {
        val steps = tourStepsFor(useRail = true)
        assertEquals(12, steps.size)
        assertTrue(steps.any { it.target == AppTourTarget.NAV_RAIL_TOGGLE })
        assertFalse(steps.any { it.target == AppTourTarget.TAB_HOME })
        assertEquals(AppTourTarget.NAV_RAIL_TOGGLE, steps[3].target)
        assertEquals(AppTourTarget.TAB_MANGA, steps[4].target)
        assertEquals(AppTourTarget.MANGA_TYPE_SWITCHER, steps[5].target)
        assertEquals(AppTourTarget.NOVEL_TABS, steps[8].target)
        assertTrue(steps.all { it.highlightRes.isNotEmpty() })
    }

    @Test
    fun detailTourStepsCoverIllustAndNovelDetailControls() {
        val illustSteps = illustDetailTourSteps()
        assertEquals(4, illustSteps.size)
        assertEquals(AppTourTarget.ILLUST_MORE_MENU, illustSteps[0].target)
        assertEquals(TourAnchorZone.TOP_BAR, illustSteps[0].zone)
        assertEquals(AppTourTarget.ILLUST_ACTION_FULLSCREEN, illustSteps[1].target)
        assertEquals(AppTourTarget.ILLUST_ACTION_BOOKMARK, illustSteps[2].target)
        assertEquals(AppTourTarget.ILLUST_ACTION_DOWNLOAD, illustSteps[3].target)
        assertTrue(illustSteps.drop(1).all { it.zone == TourAnchorZone.BOTTOM_BAR })
        assertTrue(illustSteps.all { it.highlightRes.isNotEmpty() })

        val novelSteps = novelDetailTourSteps()
        assertEquals(4, novelSteps.size)
        assertEquals(AppTourTarget.NOVEL_DETAIL_AUTHOR, novelSteps[0].target)
        assertEquals(TourAnchorZone.TOP_BAR, novelSteps[0].zone)
        assertEquals(AppTourTarget.NOVEL_DETAIL_BOOKMARK, novelSteps[1].target)
        assertEquals(AppTourTarget.NOVEL_DETAIL_WATCHLIST, novelSteps[2].target)
        assertEquals(AppTourTarget.NOVEL_DETAIL_DOWNLOAD, novelSteps[3].target)
        assertTrue(novelSteps.drop(1).all { it.zone == TourAnchorZone.BOTTOM_BAR })
        assertTrue(novelSteps.all { it.highlightRes.isNotEmpty() })
    }

    @Test
    fun resolveStepIndexPreservesAndMirrorsTargetAcrossLayoutSwitch() {
        val phoneSteps = tourStepsFor(useRail = false)
        val tabletSteps = tourStepsFor(useRail = true)

        assertEquals(5, resolveTourStepIndex(tabletSteps, AppTourTarget.MANGA_TYPE_SWITCHER))
        assertEquals(8, resolveTourStepIndex(phoneSteps, AppTourTarget.NOVEL_TABS))
        assertEquals(3, resolveTourStepIndex(phoneSteps, AppTourTarget.NAV_RAIL_TOGGLE))
        assertEquals(3, resolveTourStepIndex(tabletSteps, AppTourTarget.TAB_HOME))
        assertEquals(0, resolveTourStepIndex(tabletSteps, null))
    }
}
