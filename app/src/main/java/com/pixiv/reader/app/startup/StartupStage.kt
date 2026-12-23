package com.pixiv.reader.app.startup

import com.pixiv.reader.core.datastore.CURRENT_DISCLAIMER_VERSION
import com.pixiv.reader.feature.onboarding.ui.StartupStage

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
): StartupStage = StartupStage.from(
    disclaimerAccepted = disclaimerAcceptedVersion >= requiredDisclaimerVersion,
    appearanceReady = appearanceSetupComplete,
)
