package com.pixiv.reader.core.common

/**
 * 布尔开关四态机：请求进行中（`TURNING_*`）的 [isOn] 立即呈现目标乐观态，经 [inFlight] 防连点；
 * 由 `MessageViewModel.runToggle` 驱动（失败自动回滚原终态）。
 */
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
