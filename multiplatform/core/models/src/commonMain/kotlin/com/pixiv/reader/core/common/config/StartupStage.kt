package com.pixiv.reader.core.common.config

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

interface StartupHost {
    val accepted: Flow<Boolean>

    suspend fun acceptsBackgroundWork() = accepted.first()

    suspend fun awaitBackgroundWork() {
        accepted.first { it }
    }
}

const val CURRENT_DISCLAIMER_VERSION = 1

enum class StartupStage {
    DISCLAIMER, APPEARANCE_SETUP, READY;

    companion object {
        fun from(disclaimerAccepted: Boolean, appearanceReady: Boolean): StartupStage = when {
            !disclaimerAccepted -> DISCLAIMER
            !appearanceReady -> APPEARANCE_SETUP
            else -> READY
        }
    }
}

fun disclaimerConfirmed(version: Int, required: Int = CURRENT_DISCLAIMER_VERSION) = version >= required

/** 已有登录态或已完成旧版引导的老用户首次升级自动视为已完成外观向导，避免连续打断。 */
fun resolveInitialAppearanceSetupComplete(
    stored: Boolean?,
    onboardingComplete: Boolean,
    activeUid: Long,
): Boolean = stored ?: (onboardingComplete || activeUid > 0L)

fun resolveStartupStage(
    disclaimerAcceptedVersion: Int,
    appearanceSetupComplete: Boolean,
    requiredDisclaimerVersion: Int = CURRENT_DISCLAIMER_VERSION,
): StartupStage = StartupStage.from(
    disclaimerAccepted = disclaimerConfirmed(disclaimerAcceptedVersion, requiredDisclaimerVersion),
    appearanceReady = appearanceSetupComplete,
)
