package com.pixiv.reader.feature.reader.state

internal enum class ReaderPanel {
    PROGRESS, APPEARANCE, SEARCH,
}

internal fun ReaderPanel?.toggle(requested: ReaderPanel): ReaderPanel? =
    requested.takeUnless { this == it }

internal val ReaderFontSizeRange = 14f..24f

internal fun stepReaderFontSize(current: Float, step: Int): Float =
    (current + step).coerceIn(ReaderFontSizeRange)
