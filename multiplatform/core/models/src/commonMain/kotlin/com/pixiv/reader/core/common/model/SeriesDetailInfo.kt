package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.ToggleUiState

// 追更原始行保留在各自的分页窗口内，取消失败或撤销时按原顺序恢复。
inline fun <T> List<T>.visibleWatches(overrides: Map<Long, ToggleUiState>, id: (T) -> Long): List<T> =
    if (overrides.isEmpty()) this else filter { overrides[id(it)]?.isOn != false }

data class SeriesDetailInfo(
    val coverUrl: String?,
    val caption: String?,
    val isConcluded: Boolean?,
    val totalChars: Int = 0,
    val updatedAt: String? = null,
)
