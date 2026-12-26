package com.pixiv.reader.core.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow

/** 请求进行中立即展示目标值，失败或取消时恢复先前状态。 */
enum class ToggleUiState {
    OFF,
    ON,
    TURNING_ON,
    TURNING_OFF;

    val isOn: Boolean
        get() = this == ON || this == TURNING_ON

    val inFlight: Boolean
        get() = this == TURNING_ON || this == TURNING_OFF

    companion object {
        fun from(on: Boolean): ToggleUiState = if (on) ON else OFF
    }
}

fun MutableStateFlow<ToggleUiState>.launchToggle(
    scope: CoroutineScope,
    current: () -> Boolean,
    finish: suspend (Result<Boolean>) -> Unit,
    change: suspend (Boolean) -> Unit,
) {
    val old = value
    if (old.inFlight) return
    val enable = !old.isOn
    val pending = if (enable) ToggleUiState.TURNING_ON else ToggleUiState.TURNING_OFF
    launchChange(scope, old, pending, ToggleUiState.from(enable), current, { finish(it.map { enable }) }) {
        change(enable)
    }
}
