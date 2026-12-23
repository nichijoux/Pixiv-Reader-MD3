package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.common.config.ReaderDualPageMode
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.config.ReaderThemeMode

data class ReaderPrefsState(
    val fontSize: Float = 17f,
    /** 行距增量（em），实际行高倍数 = 1.6 + 增量。 */
    val lineHeight: Float = 0.45f,
    val fontFamily: String = "serif",
    val readerTheme: ReaderThemeMode = ReaderThemeMode.PAPER,
    val pageMode: ReaderPageMode = ReaderPageMode.SCROLL,
    /** 仅翻页与仿真模式生效。 */
    val dualPageMode: ReaderDualPageMode = ReaderDualPageMode.LANDSCAPE_OR_TABLET,
    val brightness: Float = 1f,
    val followSystem: Boolean = false,
    val customFontPath: String = "",
    val fontWeight: Int = 400,
    val paragraphIndent: Int = 2,
    val paragraphSpacing: Float = 0.6f,
    val letterSpacing: Float = 0f,
    /** 0 关闭 / 1 简体→繁体 / 2 繁体→简体 */
    val chineseConvert: Int = 0,
    /** 设置面板据此决定是否显示简繁转换区。 */
    val appLanguage: String = "system",
    val volumeKeyPaging: Boolean = false,
    val manualBrightness: Float = if (brightness < 1f) brightness else 0.7f,
) {
    // 1 表示跟随系统，切换自动亮度时保留本次阅读的手动值。
    fun withBrightness(value: Float) = copy(
        brightness = value,
        manualBrightness = if (value < 1f) value else manualBrightness,
    )
}
