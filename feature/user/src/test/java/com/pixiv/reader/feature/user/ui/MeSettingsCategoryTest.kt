package com.pixiv.reader.feature.user.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class MeSettingsCategoryTest {

    @Test
    fun externalEntryNeverExposesSiblingCategories() {
        val network = MeSettingsCategory.NETWORK
        assertEquals(listOf(network), network.visibleCategories(allowSwitch = false))
        assertEquals(MeSettingsCategory.entries, network.visibleCategories(allowSwitch = true))
        assertEquals(8, MeSettingsCategory.entries.map { it.routeValue }.distinct().size)
    }

    @Test
    fun onlyExpandedSettingsFromMainShowTheCategoryPane() {
        assertEquals(0.dp, settingsCategoryPaneWidth(412.dp, allowCategorySwitch = true))
        assertEquals(0.dp, settingsCategoryPaneWidth(839.dp, allowCategorySwitch = true))
        assertEquals(272.dp, settingsCategoryPaneWidth(840.dp, allowCategorySwitch = true))
        assertEquals(320.dp, settingsCategoryPaneWidth(1600.dp, allowCategorySwitch = true))
        assertEquals(0.dp, settingsCategoryPaneWidth(1600.dp, allowCategorySwitch = false))
    }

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
