package com.pixiv.reader.core.datastore

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.pixiv.reader.core.common.config.Tour
import org.junit.Assert.*
import org.junit.Test

class TourPreferencesTest {
    @Test fun originalFlagsBelongToFirstAccountAndReplayLeavesOthersUntouched() {
        val oldViewer = booleanPreferencesKey("viewer_gesture_hint_complete")
        val prefs = mutablePreferencesOf(KEY_ONBOARDING_COMPLETE to true, oldViewer to true,
            KEY_DISCLAIMER_ACCEPTED_VERSION to 1, KEY_THEME_MODE to 2)
        prefs.bindTours(0)
        assertNull(prefs[legacyTourOwner])
        prefs.bindTours(41)
        prefs.bindTours(82)
        assertEquals(setOf("main", "viewer"), prefs.seenTours(41))
        assertTrue(prefs.seenTours(82).isEmpty())
        prefs.editTours(82, Tour.MAIN::complete)
        prefs.editTours(82, Tour.NOVEL::complete)
        prefs.editTours(41, Tour.Companion::replay)
        assertEquals(false, prefs[oldViewer])
        assertEquals(false, prefs[KEY_ONBOARDING_COMPLETE])
        assertTrue(prefs.seenTours(41).isEmpty())
        assertEquals(setOf("main", "novel"), prefs.seenTours(82))
        prefs.editTours(41, Tour.MAIN::complete)
        prefs.editTours(82, Tour.Companion::replay)
        assertEquals(setOf("main"), prefs.seenTours(41))
        assertEquals(true, prefs[KEY_ONBOARDING_COMPLETE])
        assertEquals(1, prefs[KEY_DISCLAIMER_ACCEPTED_VERSION])
        assertEquals(2, prefs[KEY_THEME_MODE])
    }
}
