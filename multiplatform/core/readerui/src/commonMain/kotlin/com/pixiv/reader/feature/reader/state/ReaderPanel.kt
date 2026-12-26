package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.common.config.ReaderTypography

typealias ReaderPrefsState = com.pixiv.reader.core.common.config.ReaderPrefsState

internal val ReaderFontSizeRange = ReaderTypography.sizes.run { first.toFloat()..last.toFloat() }

enum class ReaderPanel {
    TOC, SEARCH, APPEARANCE, PROGRESS,
}

fun ReaderPanel?.toggle(requested: ReaderPanel): ReaderPanel? =
    requested.takeUnless { this == it }

/** 按底栏样式返回各面板展开时的水平锚点，使浮层从对应触发按钮上方平滑长出。 */
internal fun readerPanelAnchorPivotX(panel: ReaderPanel?, floating: Boolean): Float = when (panel) {
    ReaderPanel.TOC -> if (floating) 0.14f else 0.125f
    ReaderPanel.SEARCH -> if (floating) 0.42f else 0.375f
    ReaderPanel.APPEARANCE -> if (floating) 0.68f else 0.625f
    ReaderPanel.PROGRESS, null -> if (floating) 0.92f else 0.875f
}

internal fun stepReaderFontSize(current: Float, step: Int): Float =
    (current + step).coerceIn(ReaderFontSizeRange)
