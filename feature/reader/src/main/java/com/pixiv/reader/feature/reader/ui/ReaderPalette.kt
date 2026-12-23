package com.pixiv.reader.feature.reader.ui

import androidx.compose.ui.graphics.Color
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.ui.theme.ReaderDayBackground
import com.pixiv.reader.core.ui.theme.ReaderDayDivider
import com.pixiv.reader.core.ui.theme.ReaderDaySecondary
import com.pixiv.reader.core.ui.theme.ReaderDayText
import com.pixiv.reader.core.ui.theme.ReaderDayTopBar
import com.pixiv.reader.core.ui.theme.ReaderDeepBlackBackground
import com.pixiv.reader.core.ui.theme.ReaderDeepBlackDivider
import com.pixiv.reader.core.ui.theme.ReaderDeepBlackSecondary
import com.pixiv.reader.core.ui.theme.ReaderDeepBlackText
import com.pixiv.reader.core.ui.theme.ReaderDeepBlackTopBar
import com.pixiv.reader.core.ui.theme.ReaderNightBackground
import com.pixiv.reader.core.ui.theme.ReaderNightDivider
import com.pixiv.reader.core.ui.theme.ReaderNightSecondary
import com.pixiv.reader.core.ui.theme.ReaderNightText
import com.pixiv.reader.core.ui.theme.ReaderNightTopBar
import com.pixiv.reader.core.ui.theme.ReaderPaperBackground
import com.pixiv.reader.core.ui.theme.ReaderPaperDivider
import com.pixiv.reader.core.ui.theme.ReaderPaperSecondary
import com.pixiv.reader.core.ui.theme.ReaderPaperText
import com.pixiv.reader.core.ui.theme.ReaderPaperTopBar

/**
 * 阅读器 4 套独立调色板（色值来自 core:ui/theme/Color.kt，禁止裸色值；正文与工具栏不得引入应用主题色渐变）。
 */
data class ReaderThemeColors(
    val background: Color,
    val text: Color,
    val secondary: Color,
    val divider: Color,
    val topBar: Color,
)

fun readerThemeColors(theme: ReaderThemeMode): ReaderThemeColors = when (theme) {
    ReaderThemeMode.DAY -> ReaderThemeColors(
        background = ReaderDayBackground,
        text = ReaderDayText,
        secondary = ReaderDaySecondary,
        divider = ReaderDayDivider,
        topBar = ReaderDayTopBar,
    )
    ReaderThemeMode.PAPER -> ReaderThemeColors(
        background = ReaderPaperBackground,
        text = ReaderPaperText,
        secondary = ReaderPaperSecondary,
        divider = ReaderPaperDivider,
        topBar = ReaderPaperTopBar,
    )
    ReaderThemeMode.NIGHT -> ReaderThemeColors(
        background = ReaderNightBackground,
        text = ReaderNightText,
        secondary = ReaderNightSecondary,
        divider = ReaderNightDivider,
        topBar = ReaderNightTopBar,
    )
    ReaderThemeMode.DEEP_BLACK -> ReaderThemeColors(
        background = ReaderDeepBlackBackground,
        text = ReaderDeepBlackText,
        secondary = ReaderDeepBlackSecondary,
        divider = ReaderDeepBlackDivider,
        topBar = ReaderDeepBlackTopBar,
    )
}
