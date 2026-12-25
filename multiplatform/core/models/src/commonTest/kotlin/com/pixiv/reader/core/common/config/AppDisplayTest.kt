package com.pixiv.reader.core.common.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppDisplayTest {
    @Test fun systemThemeTracksChangesAndStoredThemeValuesRoundTrip() {
        for (mode in ThemeMode.entries) {
            assertEquals(mode, ThemeMode.fromName(mode.preferenceName))
            assertEquals(mode, ThemeMode.from(mode.value))
        }
        assertFalse(ThemeMode.fromName("unknown").isDark(false))
        assertTrue(ThemeMode.from(-1).isDark(true))
        assertTrue(ThemeMode.DARK.isDark(false))
        assertFalse(ThemeMode.LIGHT.isDark(true))
    }

    @Test fun platformLimitsAndUserEditsAreSeparateFromFollowingTheSystem() {
        assertNull(AppFontScale.overrideOrNull(1.25f, true))
        assertEquals(1.25f, AppFontScale.overrideOrNull(1.25f, false))
        assertEquals(1f, AppFontScale.overrideOrNull(Float.NaN, false))
        assertEquals(.6f, AppFontScale.display(.6f))
        assertEquals(.75f, AppFontScale.display(.6f, .75f))
        assertEquals(2f, AppFontScale.display(3f))
    }

    @Test fun regionalAndInterfaceLanguageKeysUseTheSameApiCodes() {
        for (tag in listOf("zh-TW", "zh-HK", "zh-MO", "zh-Hant", "ZH_hant_HK")) {
            assertEquals("zh-TW", AppLanguage.requestCode(tag))
        }
        assertEquals("system", AppLanguage.from(null))
        assertEquals("system", AppLanguage.from("fr"))
        assertEquals("zh-CN", AppLanguage.requestCode("zh-Hans-CN"))
        assertEquals("ja", AppLanguage.requestCode("ja-JP"))
        assertEquals("en", AppLanguage.requestCode("fr-CA"))
    }
}
