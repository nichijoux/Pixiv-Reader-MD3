package com.pixiv.reader.app.startup

import com.pixiv.reader.core.datastore.CURRENT_DISCLAIMER_VERSION

internal enum class StartupStage {
    DISCLAIMER,
    APPEARANCE_SETUP,
    READY,
}

internal fun resolveStartupStage(
    disclaimerAcceptedVersion: Int,
    requiredDisclaimerVersion: Int = CURRENT_DISCLAIMER_VERSION,
    appearanceSetupComplete: Boolean = true,
): StartupStage = when {
    disclaimerAcceptedVersion < requiredDisclaimerVersion -> StartupStage.DISCLAIMER
    !appearanceSetupComplete -> StartupStage.APPEARANCE_SETUP
    else -> StartupStage.READY
}
