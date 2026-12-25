package com.pixiv.reader.app.startup

import com.pixiv.reader.core.common.config.StartupStage
import com.pixiv.reader.core.common.config.resolveInitialAppearanceSetupComplete
import com.pixiv.reader.core.common.config.resolveStartupStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupStageTest {

    @Test
    fun `未确认免责声明时始终优先展示免责声明`() {
        assertEquals(
            StartupStage.DISCLAIMER,
            resolveStartupStage(
                disclaimerAcceptedVersion = 0,
                appearanceSetupComplete = false,
                requiredDisclaimerVersion = 1,
            ),
        )
        assertEquals(
            StartupStage.DISCLAIMER,
            resolveStartupStage(
                disclaimerAcceptedVersion = 0,
                appearanceSetupComplete = true,
                requiredDisclaimerVersion = 1,
            ),
        )
    }

    @Test
    fun `免责声明版本升级后旧版本用户需重新确认`() {
        assertEquals(
            StartupStage.DISCLAIMER,
            resolveStartupStage(
                disclaimerAcceptedVersion = 1,
                appearanceSetupComplete = true,
                requiredDisclaimerVersion = 2,
            ),
        )
    }

    @Test
    fun `已确认当前或更高版本时按外观自定义状态进入下一阶段`() {
        assertEquals(
            StartupStage.APPEARANCE_SETUP,
            resolveStartupStage(
                disclaimerAcceptedVersion = 1,
                appearanceSetupComplete = false,
                requiredDisclaimerVersion = 1,
            ),
        )
        assertEquals(
            StartupStage.READY,
            resolveStartupStage(
                disclaimerAcceptedVersion = 1,
                appearanceSetupComplete = true,
                requiredDisclaimerVersion = 1,
            ),
        )
        assertEquals(
            StartupStage.READY,
            resolveStartupStage(
                disclaimerAcceptedVersion = 2,
                appearanceSetupComplete = true,
                requiredDisclaimerVersion = 1,
            ),
        )
    }

    @Test
    fun `老用户升级自动跳过外观向导且新用户保留展示`() {
        assertFalse(
            resolveInitialAppearanceSetupComplete(
                stored = null,
                onboardingComplete = false,
                activeUid = 0L,
            ),
        )
        assertTrue(
            resolveInitialAppearanceSetupComplete(
                stored = null,
                onboardingComplete = false,
                activeUid = 12345L,
            ),
        )
        assertTrue(
            resolveInitialAppearanceSetupComplete(
                stored = null,
                onboardingComplete = true,
                activeUid = 0L,
            ),
        )
        assertFalse(
            resolveInitialAppearanceSetupComplete(
                stored = false,
                onboardingComplete = true,
                activeUid = 12345L,
            ),
        )
        assertTrue(
            resolveInitialAppearanceSetupComplete(
                stored = true,
                onboardingComplete = false,
                activeUid = 0L,
            ),
        )
    }
}
