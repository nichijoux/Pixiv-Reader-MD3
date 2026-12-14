package com.pixiv.reader.feature.user.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MeSettingsCategoryTest {

    @Test
    fun parseMatchesKnownRouteValuesAndFallsBackToAppearance() {
        assertEquals(MeSettingsCategory.APPEARANCE, MeSettingsCategory.parse("appearance"))
        assertEquals(MeSettingsCategory.BROWSE, MeSettingsCategory.parse("browse"))
        assertEquals(MeSettingsCategory.TRANSLATION, MeSettingsCategory.parse("translation"))
        assertEquals(MeSettingsCategory.NETWORK, MeSettingsCategory.parse("network"))
        assertEquals(MeSettingsCategory.PRIVACY, MeSettingsCategory.parse("privacy"))
        assertEquals(MeSettingsCategory.DESKTOP_WALLPAPER, MeSettingsCategory.parse("desktop_wallpaper"))
        assertEquals(MeSettingsCategory.STORAGE, MeSettingsCategory.parse("storage"))
        assertEquals(MeSettingsCategory.ABOUT, MeSettingsCategory.parse("about"))
        assertEquals(MeSettingsCategory.APPEARANCE, MeSettingsCategory.parse(null))
        assertEquals(MeSettingsCategory.APPEARANCE, MeSettingsCategory.parse("unknown"))
    }
}
