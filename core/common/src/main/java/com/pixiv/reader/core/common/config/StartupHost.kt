package com.pixiv.reader.core.common.config

import android.content.Context

interface StartupHost {
    suspend fun acceptsBackgroundWork(): Boolean
}

// 系统可能在没有 Activity 的情况下恢复旧任务，确认前保留原 WorkSpec 等待重试。
suspend fun Context.canStartBackgroundWork(): Boolean =
    (applicationContext as? StartupHost)?.acceptsBackgroundWork() == true
