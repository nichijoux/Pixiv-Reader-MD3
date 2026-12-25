package com.pixiv.reader.core.common.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FirstRunTest {
    @Test fun confirmationAlwaysPrecedesAppearanceAndLogin() {
        for (uid in listOf(0L, 41L)) {
            for (oldTour in listOf(false, true)) {
                for (stored in listOf(null, false, true)) {
                    val appearance = resolveInitialAppearanceSetupComplete(stored, oldTour, uid)
                    assertEquals(stored ?: (uid != 0L || oldTour), appearance)
                    assertEquals(StartupStage.DISCLAIMER, resolveStartupStage(1, appearance, 2))
                    val expected = if (appearance) StartupStage.READY else StartupStage.APPEARANCE_SETUP
                    assertEquals(expected, resolveStartupStage(2, appearance, 2))
                }
            }
        }
        assertFalse(disclaimerConfirmed(0))
        assertTrue(disclaimerConfirmed(CURRENT_DISCLAIMER_VERSION))
    }
}
