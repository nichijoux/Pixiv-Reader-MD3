package com.pixiv.reader.feature.onboarding.ui

import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppTourStepsTest {

    @Test
    fun phoneStepsIncludeFeedChipsAndHomeNavGestures() {
        val steps = tourStepsFor(useRail = false)
        assertEquals(8, steps.size)
        assertFalse(steps.any { it.target == AppTourTarget.NAV_RAIL_TOGGLE })
        assertTrue(steps.any { it.target == AppTourTarget.HOME_FEED_CHIPS })
        assertTrue(steps.any { it.target == AppTourTarget.TAB_HOME })
        assertEquals(AppTourTarget.HOME_SEARCH, steps.first().target)
        assertEquals(AppTourTarget.HOME_FEED_CHIPS, steps[2].target)
        assertEquals(AppTourTarget.TAB_HOME, steps[3].target)
        assertEquals(AppTourTarget.TAB_ME, steps.last().target)
        assertTrue(steps.all { it.highlightRes.isNotEmpty() })
    }

    @Test
    fun tabletStepsReplaceHomeNavStepWithRailToggle() {
        val steps = tourStepsFor(useRail = true)
        assertEquals(8, steps.size)
        assertTrue(steps.any { it.target == AppTourTarget.NAV_RAIL_TOGGLE })
        assertFalse(steps.any { it.target == AppTourTarget.TAB_HOME })
        assertEquals(AppTourTarget.NAV_RAIL_TOGGLE, steps[3].target)
        assertEquals(AppTourTarget.TAB_MANGA, steps[4].target)
        assertTrue(steps.all { it.highlightRes.isNotEmpty() })
    }

    @Test
    fun resolveStepIndexPreservesAndMirrorsTargetAcrossLayoutSwitch() {
        val phoneSteps = tourStepsFor(useRail = false)
        val tabletSteps = tourStepsFor(useRail = true)

        assertEquals(4, resolveTourStepIndex(tabletSteps, AppTourTarget.TAB_MANGA))
        assertEquals(4, resolveTourStepIndex(phoneSteps, AppTourTarget.TAB_MANGA))
        assertEquals(3, resolveTourStepIndex(phoneSteps, AppTourTarget.NAV_RAIL_TOGGLE))
        assertEquals(3, resolveTourStepIndex(tabletSteps, AppTourTarget.TAB_HOME))
        assertEquals(0, resolveTourStepIndex(tabletSteps, null))
    }
}
