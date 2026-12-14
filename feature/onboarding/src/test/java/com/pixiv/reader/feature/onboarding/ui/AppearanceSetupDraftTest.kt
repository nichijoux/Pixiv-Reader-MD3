package com.pixiv.reader.feature.onboarding.ui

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
        assertEquals(ThemeMode.FOLLOW_SYSTEM, initial.themeMode)
        assertTrue(initial.dynamicColor)
        assertFalse(initial.colorStyleEnabled)
        assertEquals(BottomNavBarStyle.DOCKED, initial.bottomNavBarStyle)
        assertFalse(initial.illustCompactCard)
        assertFalse(initial.hasChangesComparedTo(initial))

        val edited = initial.copy(
            themeMode = ThemeMode.DARK,
            colorStyleEnabled = true,
            illustCompactCard = true,
        )
        assertTrue(edited.hasChangesComparedTo(initial))
        // 未触碰的隐藏字段（如平板下隐藏的底栏样式）保持原值不被重置
        assertEquals(BottomNavBarStyle.DOCKED, edited.bottomNavBarStyle)

        val reverted = edited.copy(
            themeMode = ThemeMode.FOLLOW_SYSTEM,
            colorStyleEnabled = false,
            illustCompactCard = false,
        )
        assertFalse(reverted.hasChangesComparedTo(initial))
    }
}
