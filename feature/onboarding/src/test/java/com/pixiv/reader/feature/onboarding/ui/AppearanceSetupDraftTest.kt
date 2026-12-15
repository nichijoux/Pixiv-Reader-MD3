package com.pixiv.reader.feature.onboarding.ui

import com.pixiv.reader.core.common.config.AppLanguage
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceSetupDraftTest {

    @Test
    fun `草稿默认值与应用初始外观一致且变更可追踪`() {
        val initial = AppearanceSetupDraft()
        assertEquals(AppLanguage.SYSTEM, initial.appLanguage)
        assertEquals(ThemeMode.FOLLOW_SYSTEM, initial.themeMode)
        assertTrue(initial.dynamicColor)
        assertFalse(initial.colorStyleEnabled)
        assertEquals(BottomNavBarStyle.DOCKED, initial.bottomNavBarStyle)
        assertFalse(initial.illustCompactCard)
        assertEquals(0, initial.waterfallColumnsPortrait)
        assertEquals(0, initial.waterfallColumnsLandscape)
        assertFalse(initial.hasChangesComparedTo(initial))

        val edited = initial.copy(
            appLanguage = AppLanguage.EN,
            themeMode = ThemeMode.DARK,
            colorStyleEnabled = true,
            illustCompactCard = true,
            waterfallColumnsPortrait = 3,
        )
        assertTrue(edited.hasChangesComparedTo(initial))
        // 未触碰的隐藏字段（如平板下隐藏的底栏样式与横屏列数）保持原值不被重置
        assertEquals(BottomNavBarStyle.DOCKED, edited.bottomNavBarStyle)
        assertEquals(0, edited.waterfallColumnsLandscape)

        val reverted = edited.copy(
            appLanguage = AppLanguage.SYSTEM,
            themeMode = ThemeMode.FOLLOW_SYSTEM,
            colorStyleEnabled = false,
            illustCompactCard = false,
            waterfallColumnsPortrait = 0,
        )
        assertFalse(reverted.hasChangesComparedTo(initial))
    }

    @Test
    fun `分步向导恒以语言开场并按设备能力裁剪动态色与底栏步骤`() {
        val phoneModern = appearanceSetupSteps(showDynamicColor = true, showBottomBar = true)
        assertEquals(
            listOf(
                AppearanceSetupStep.LANGUAGE,
                AppearanceSetupStep.THEME_MODE,
                AppearanceSetupStep.DYNAMIC_COLOR,
                AppearanceSetupStep.COLOR_STYLE,
                AppearanceSetupStep.BOTTOM_NAV_BAR,
                AppearanceSetupStep.CARD_STYLE,
                AppearanceSetupStep.WATERFALL_COLUMNS,
            ),
            phoneModern,
        )

        val tabletModern = appearanceSetupSteps(showDynamicColor = true, showBottomBar = false)
        assertEquals(AppearanceSetupStep.LANGUAGE, tabletModern.first())
        assertFalse(AppearanceSetupStep.BOTTOM_NAV_BAR in tabletModern)
        assertEquals(6, tabletModern.size)

        val tabletLegacy = appearanceSetupSteps(showDynamicColor = false, showBottomBar = false)
        assertEquals(AppearanceSetupStep.LANGUAGE, tabletLegacy.first())
        assertEquals(AppearanceSetupStep.WATERFALL_COLUMNS, tabletLegacy.last())
        assertFalse(AppearanceSetupStep.DYNAMIC_COLOR in tabletLegacy)
        assertFalse(AppearanceSetupStep.BOTTOM_NAV_BAR in tabletLegacy)
        assertEquals(5, tabletLegacy.size)
    }

    @Test
    fun `旋转或折叠增删步骤时页码按步骤身份精确重映射`() {
        val phoneSteps = appearanceSetupSteps(showDynamicColor = true, showBottomBar = true)
        val tabletSteps = appearanceSetupSteps(showDynamicColor = true, showBottomBar = false)

        // 原在 CARD_STYLE（手机下标 5），切平板移除底栏步骤后应映射到平板下标 4（仍是 CARD_STYLE）
        val cardIndexOnTablet = remapStepIndex(
            previousStep = AppearanceSetupStep.CARD_STYLE,
            newSteps = tabletSteps,
            fallbackIndex = 5,
        )
        assertEquals(AppearanceSetupStep.CARD_STYLE, tabletSteps[cardIndexOnTablet])

        // 原在 BOTTOM_NAV_BAR（手机下标 4），切平板被移除后应顺延到紧邻的 CARD_STYLE
        val removedStepMapped = remapStepIndex(
            previousStep = AppearanceSetupStep.BOTTOM_NAV_BAR,
            newSteps = tabletSteps,
            fallbackIndex = 4,
        )
        assertEquals(AppearanceSetupStep.CARD_STYLE, tabletSteps[removedStepMapped])

        // 从平板切回手机时，WATERFALL_COLUMNS 从下标 5 映射回下标 6
        val waterfallOnPhone = remapStepIndex(
            previousStep = AppearanceSetupStep.WATERFALL_COLUMNS,
            newSteps = phoneSteps,
            fallbackIndex = 5,
        )
        assertEquals(AppearanceSetupStep.WATERFALL_COLUMNS, phoneSteps[waterfallOnPhone])
    }

    @Test
    fun `自动瀑布流列数与真实 Adaptive 网格及宽屏侧栏计算一致`() {
        assertEquals(2, resolveAutoWaterfallColumns(360))
        assertEquals(2, resolveAutoWaterfallColumns(412))
        assertEquals(3, resolveAutoWaterfallColumns(600))
        assertEquals(4, resolveAutoWaterfallColumns(840))
        assertEquals(5, resolveAutoWaterfallColumns(1024))
    }

    @Test
    fun `草稿 Saver 兼容 8 字段新格式、5 字段旧格式与异常残缺数据`() {
        val restoredNew = restoreAppearanceSetupDraft(
            listOf(
                AppLanguage.EN,
                ThemeMode.DARK.value,
                false,
                true,
                BottomNavBarStyle.FLOATING_CAPSULE.value,
                true,
                3,
                4,
            ),
        )
        assertEquals(
            AppearanceSetupDraft(
                appLanguage = AppLanguage.EN,
                themeMode = ThemeMode.DARK,
                dynamicColor = false,
                colorStyleEnabled = true,
                bottomNavBarStyle = BottomNavBarStyle.FLOATING_CAPSULE,
                illustCompactCard = true,
                waterfallColumnsPortrait = 3,
                waterfallColumnsLandscape = 4,
            ),
            restoredNew,
        )

        val restoredLegacy = restoreAppearanceSetupDraft(
            listOf(
                ThemeMode.LIGHT.value,
                false,
                true,
                BottomNavBarStyle.FLOATING_CAPSULE.value,
                true,
            ),
        )
        assertEquals(
            AppearanceSetupDraft(
                appLanguage = AppLanguage.SYSTEM,
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
                colorStyleEnabled = true,
                bottomNavBarStyle = BottomNavBarStyle.FLOATING_CAPSULE,
                illustCompactCard = true,
                waterfallColumnsPortrait = 0,
                waterfallColumnsLandscape = 0,
            ),
            restoredLegacy,
        )

        val restoredCorrupted = restoreAppearanceSetupDraft(listOf(999, "bad"))
        assertEquals(AppearanceSetupDraft(), restoredCorrupted)
        assertEquals(AppearanceSetupDraft(), restoreAppearanceSetupDraft(emptyList()))
    }

    @Test
    fun `本地预览图资源 URI 格式符合 Coil ResourceUriFetcher 契约`() {
        assertEquals(
            "android.resource://com.pixiv.reader/2131230890",
            localDrawableResourceUri("com.pixiv.reader", 2131230890),
        )
    }
}
