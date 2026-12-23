package com.pixiv.reader.core.ui.component.layout

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val LIST_MAX_WIDTH_DP = 760
private const val PANE_GAP_DP = 24
private const val PANE_MIN_DP = 280
private const val PANE_MAX_DP = 460
internal const val LIST_MIN_DP = 400
private const val PANE_WIDTH_FRACTION = 0.34f

internal fun detailPaneWidth(contentWidth: Float, minListWidth: Float = LIST_MIN_DP.toFloat()): Float? {
    val pane = (contentWidth * PANE_WIDTH_FRACTION).coerceIn(PANE_MIN_DP.toFloat(), PANE_MAX_DP.toFloat())
    val list = contentWidth - pane - PANE_GAP_DP
    return if (list >= minListWidth) pane else null
}

/** 宽度只决定能否并排；详情是否打开完全由调用方的选中项决定。 */
internal class ListDetailLayout(
    availableWidth: Dp,
    selected: Any?,
    minListWidth: Dp = LIST_MIN_DP.dp,
) {
    private val pane = detailPaneWidth(availableWidth.value, minListWidth.value)?.dp
    val paneEnabled = pane != null
    val showDetail = selected != null
    val showList = paneEnabled || !showDetail
    val listWidth = if (pane != null) {
        availableWidth - pane - PANE_GAP_DP.dp
    } else {
        minOf(LIST_MAX_WIDTH_DP.dp, availableWidth)
    }
    val detailWidth = pane ?: availableWidth
}
