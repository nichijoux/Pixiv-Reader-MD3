package com.pixiv.reader.core.common.config

data class ReaderPrefsState(
    val fontSize: Float = ReaderTypography.SIZE.toFloat(),
    /** 行距增量（em），实际行高倍数 = 1.6 + 增量。 */
    val lineHeight: Float = ReaderTypography.LINE,
    val fontFamily: String = ReaderTypography.FAMILY,
    val readerTheme: ReaderThemeMode = ReaderThemeMode.PAPER,
    val pageMode: ReaderPageMode = ReaderPageMode.SCROLL,
    /** 仅翻页与仿真模式生效。 */
    val dualPageMode: ReaderDualPageMode = ReaderDualPageMode.LANDSCAPE_OR_TABLET,
    val brightness: Float = 1f,
    val followSystem: Boolean = false,
    val customFontPath: String = "",
    val fontWeight: Int = ReaderTypography.WEIGHT,
    val paragraphIndent: Int = ReaderTypography.INDENT,
    val paragraphSpacing: Float = ReaderTypography.PARAGRAPH,
    val letterSpacing: Float = ReaderTypography.LETTER,
    /** 0 关闭 / 1 简体→繁体 / 2 繁体→简体 */
    val chineseConvert: Int = 0,
    /** 设置面板据此决定是否显示简繁转换区。 */
    val appLanguage: String = "system",
    val volumeKeyPaging: Boolean = false,
    val manualBrightness: Float = if (brightness < 1f) brightness else 0.7f,
) {
    fun forDisplay(customAvailable: Boolean) = copy(
        fontSize = if (fontSize.isFinite()) fontSize.coerceIn(ReaderTypography.sizes.first.toFloat(), ReaderTypography.sizes.last.toFloat()) else ReaderTypography.SIZE.toFloat(),
        lineHeight = ReaderTypography.lineSpacing(lineHeight),
        fontFamily = ReaderTypography.family(fontFamily, customAvailable),
        customFontPath = if (customAvailable) customFontPath else "",
        fontWeight = fontWeight.coerceIn(100, 900),
        paragraphIndent = paragraphIndent.coerceIn(0, 4),
        paragraphSpacing = ReaderTypography.paragraphSpacing(paragraphSpacing),
        letterSpacing = ReaderTypography.letterSpacing(letterSpacing),
        chineseConvert = chineseConvert.coerceIn(0, 2),
        brightness = ReaderTypography.brightness(brightness),
        manualBrightness = ReaderTypography.manualBrightness(manualBrightness),
    )

    fun effectiveTheme(dark: Boolean) = when {
        !followSystem -> readerTheme
        dark -> ReaderThemeMode.NIGHT
        else -> ReaderThemeMode.PAPER
    }

    fun showChineseConvert(systemLanguage: String) = when (appLanguage) {
        AppLanguage.ZH, AppLanguage.ZH_TW -> true
        AppLanguage.EN, AppLanguage.JA -> false
        else -> systemLanguage.startsWith("zh")
    }

    // 1 表示跟随系统，切换自动亮度时保留本次阅读的手动值。
    fun withBrightness(value: Float) = copy(
        brightness = value,
        manualBrightness = if (value < 1f) value else manualBrightness,
    )
}

fun interface ReaderEdit {
    fun apply(current: ReaderPrefsState): ReaderPrefsState

    // 两端都保留配色、翻页方式和已安装字体。持久层还需清除旧版的排版覆盖值。
    data object ResetTypography : ReaderEdit {
        override fun apply(current: ReaderPrefsState): ReaderPrefsState {
            val defaults = ReaderPrefsState()
            return current.copy(
                fontSize = defaults.fontSize,
                fontWeight = defaults.fontWeight,
                fontFamily = defaults.fontFamily,
                paragraphIndent = defaults.paragraphIndent,
                paragraphSpacing = defaults.paragraphSpacing,
                lineHeight = defaults.lineHeight,
                letterSpacing = defaults.letterSpacing,
                dualPageMode = defaults.dualPageMode,
            )
        }
    }
}
