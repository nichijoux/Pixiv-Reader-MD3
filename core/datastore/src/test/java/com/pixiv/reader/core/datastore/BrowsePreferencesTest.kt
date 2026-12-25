package com.pixiv.reader.core.datastore

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.pixiv.reader.core.common.config.IllustDisplayConfig
import org.junit.Assert.*
import org.junit.Test

class BrowsePreferencesTest {
    @Test fun androidDefaultsAndRotationPreserveTheTwoColumnKeys() {
        val prefs = mutablePreferencesOf()
        assertEquals(IllustDisplayConfig(), prefs.imageDisplay())
        val portrait = intPreferencesKey("waterfall_columns_portrait")
        val landscape = intPreferencesKey("waterfall_columns_landscape")
        prefs[landscape] = 5
        assertNull(prefs.imageDisplay().resolvedColumns(false))
        prefs[portrait] = 2
        prefs[intPreferencesKey("detail_image_quality")] = 1
        prefs[intPreferencesKey("thumb_image_quality")] = 1
        prefs[booleanPreferencesKey("double_tap_bookmark")] = false
        prefs[KEY_ILLUST_COMPACT_CARD] = true
        val before = prefs.imageDisplay()
        prefs[KEY_APP_LANGUAGE] = "ja"
        prefs[KEY_APP_FONT_FOLLOW_SYSTEM] = true
        assertEquals(before, prefs.imageDisplay())
        assertEquals(IllustDisplayConfig.fromPreferences(2, 5, true, 1, 1, false), before)
        assertFalse(before.shouldUseOriginalDetail())
        assertTrue(before.copy(isUnmeteredNetwork = true).shouldUseOriginalDetail())
        prefs[portrait] = -8
        assertEquals(0, prefs.imageDisplay().portraitColumns)
        assertEquals(-8, prefs[portrait])
        assertEquals(5, prefs.imageDisplay().landscapeColumns)
    }
}
