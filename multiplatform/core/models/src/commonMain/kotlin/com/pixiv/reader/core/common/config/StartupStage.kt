package com.pixiv.reader.core.common.config

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

interface StartupHost {
    val accepted: Flow<Boolean>

    suspend fun acceptsBackgroundWork() = accepted.first()

    // 已确认时先恢复后台任务。首次运行必须先让宿主显示确认页，不能等待尚未显示的按钮。
    suspend fun startWhenAccepted(
        current: () -> Boolean = { true },
        ready: () -> Unit = {},
        start: suspend () -> Unit,
    ): Boolean {
        var visible = false
        val granted = accepted.first { allowed ->
            if (!allowed && !visible && current()) {
                ready()
                visible = true
            }
            allowed || !current()
        }
        if (!granted || !current()) return false
        start()
        if (!current()) return false
        if (!visible) ready()
        return true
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
