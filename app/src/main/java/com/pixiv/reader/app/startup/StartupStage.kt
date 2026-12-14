package com.pixiv.reader.app.startup

import com.pixiv.reader.core.datastore.CURRENT_DISCLAIMER_VERSION

internal enum class StartupStage {
    DISCLAIMER,
    APPEARANCE_SETUP,
    READY,
}

/** 已有登录态或已完成旧版引导的老用户首次升级自动视为已完成外观向导，避免连续打断。 */
internal fun resolveInitialAppearanceSetupComplete(
    stored: Boolean?,
    onboardingComplete: Boolean,
    activeUid: Long,
): Boolean = stored ?: (onboardingComplete || activeUid > 0L)

internal fun resolveStartupStage(
    disclaimerAcceptedVersion: Int,
    appearanceSetupComplete: Boolean,
    requiredDisclaimerVersion: Int = CURRENT_DISCLAIMER_VERSION,
): StartupStage = when {
    disclaimerAcceptedVersion < requiredDisclaimerVersion -> StartupStage.DISCLAIMER
    !appearanceSetupComplete -> StartupStage.APPEARANCE_SETUP
    else -> StartupStage.READY
}
