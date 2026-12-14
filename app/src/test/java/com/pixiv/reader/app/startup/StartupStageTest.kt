package com.pixiv.reader.app.startup

import org.junit.Assert.assertEquals
import org.junit.Test

class StartupStageTest {

    @Test
    fun `未确认免责声明时始终优先展示免责声明`() {
        assertEquals(
            StartupStage.DISCLAIMER,
            resolveStartupStage(
                disclaimerAcceptedVersion = 0,
                requiredDisclaimerVersion = 1,
                appearanceSetupComplete = false,
            ),
        )
        assertEquals(
            StartupStage.DISCLAIMER,
            resolveStartupStage(
                disclaimerAcceptedVersion = 0,
                requiredDisclaimerVersion = 1,
                appearanceSetupComplete = true,
            ),
        )
    }

    @Test
    fun `免责声明版本升级后旧版本用户需重新确认`() {
        assertEquals(
            StartupStage.DISCLAIMER,
            resolveStartupStage(
                disclaimerAcceptedVersion = 1,
                requiredDisclaimerVersion = 2,
                appearanceSetupComplete = true,
            ),
        )
    }

    @Test
    fun `已确认当前或更高版本时按外观自定义状态进入下一阶段`() {
        assertEquals(
            StartupStage.APPEARANCE_SETUP,
            resolveStartupStage(
                disclaimerAcceptedVersion = 1,
                requiredDisclaimerVersion = 1,
                appearanceSetupComplete = false,
            ),
        )
        assertEquals(
            StartupStage.READY,
            resolveStartupStage(
                disclaimerAcceptedVersion = 1,
                requiredDisclaimerVersion = 1,
                appearanceSetupComplete = true,
            ),
        )
        assertEquals(
            StartupStage.READY,
            resolveStartupStage(
                disclaimerAcceptedVersion = 2,
                requiredDisclaimerVersion = 1,
                appearanceSetupComplete = true,
            ),
        )
    }
}
