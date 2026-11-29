package com.pixiv.reader.feature.onboarding.ui

import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppTourStepsTest {

    @Test
    fun phoneStepsExcludeRailToggleAndKeepSixSteps() {
        val steps = tourStepsFor(useRail = false)
        assertEquals(6, steps.size)
        assertFalse(steps.any { it.target == AppTourTarget.NAV_RAIL_TOGGLE })
        assertEquals(AppTourTarget.HOME_SEARCH, steps.first().target)
        assertEquals(AppTourTarget.TAB_ME, steps.last().target)
    }

    @Test
    fun tabletStepsIncludeRailToggleAfterTopBarSteps() {
        val steps = tourStepsFor(useRail = true)
        assertEquals(7, steps.size)
        assertTrue(steps.any { it.target == AppTourTarget.NAV_RAIL_TOGGLE })
        assertEquals(AppTourTarget.NAV_RAIL_TOGGLE, steps[2].target)
        assertEquals(AppTourTarget.TAB_MANGA, steps[3].target)
    }

    @Test
    fun resolveStepIndexPreservesTargetAcrossLayoutSwitch() {
        val phoneSteps = tourStepsFor(useRail = false)
        val tabletSteps = tourStepsFor(useRail = true)

        assertEquals(3, resolveTourStepIndex(tabletSteps, AppTourTarget.TAB_MANGA))
        assertEquals(2, resolveTourStepIndex(phoneSteps, AppTourTarget.TAB_MANGA))
        assertEquals(2, resolveTourStepIndex(phoneSteps, AppTourTarget.NAV_RAIL_TOGGLE))
        assertEquals(0, resolveTourStepIndex(tabletSteps, null))
    }
}
