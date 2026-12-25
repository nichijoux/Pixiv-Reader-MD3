package com.pixiv.reader.feature.reader.ui

import androidx.compose.runtime.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.intl.Locale
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.feature.reader.state.ReaderPrefsState
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.design.ReaderFonts
import com.pixiv.reader.shared.resources.*
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AppearancePanel(
    prefs: ReaderPrefsState,
    theme: ReaderThemeMode,
    colors: ReaderThemeColors,
    enabled: Boolean,
    fonts: ReaderFonts?,
    onFontChanged: (FontFamily?) -> Unit,
) {
    val app = LocalApp.current
    var clear by remember { mutableStateOf(false) }
    fun update(transform: (Preferences) -> Preferences) {
        app.runTask { app.changePreferences(transform) }
    }
    fun importFont() {
        if (fonts == null) return
        app.runTask {
            val font = fonts.importFont() ?: return@runTask
            onFontChanged(font)
            app.changePreferences { it.copy(fontFamily = "custom") }
        }
    }
    if (clear) ConfirmDialog(
        title = stringResource(Res.string.reader_settings_clear_font_title),
        message = stringResource(Res.string.reader_settings_clear_font_message),
        confirmText = stringResource(Res.string.reader_settings_clear),
        onConfirm = {
            clear = false
            app.runTask {
                fonts?.clearFont()
                onFontChanged(null)
                app.changePreferences { it.copy(fontFamily = "serif") }
            }
        },
        onDismiss = { clear = false },
    )
    ReaderSettingsPanel(
        prefs = prefs,
        effectiveTheme = theme,
        themeColors = colors,
        showChineseConvert = prefs.showChineseConvert(Locale.current.language),
        enabled = enabled,
        onChineseConvertChange = { value -> update { it.copy(convert = value) } },
        onFontSizeChange = { value -> update { it.copy(readerSize = value.roundToInt()) } },
        onLineHeightChange = { value -> update { it.copy(lineSpacing = value) } },
        onFontFamilyChange = { value ->
            if (value == "custom" && prefs.customFontPath.isBlank()) importFont()
            else update { it.copy(fontFamily = value) }
        },
        onFontWeightChange = { value -> update { it.copy(readerWeight = value) } },
        onParagraphIndentChange = { value -> update { it.copy(readerIndent = value) } },
        onParagraphSpacingChange = { value -> update { it.copy(paragraphSpacing = value) } },
        onLetterSpacingChange = { value -> update { it.copy(letterSpacing = value) } },
        onThemeChange = { value -> update { it.copy(readerTheme = value.value, readerFollowSystem = false) } },
        onPageModeChange = { value -> update { it.copy(readerMode = value.value) } },
        onDualPageModeChange = { value -> update { it.copy(dualPage = value.value != 0, readerDualMode = value.value) } },
        onBrightnessChange = { value -> update { it.copy(
            readerBrightness = value, readerManualBrightness = if (value < 1f) value else it.readerManualBrightness,
        ) } },
        onFollowSystemChange = { value -> update { it.copy(readerFollowSystem = value) } },
        onVolumeKeyPagingChange = null,
        onResetTypography = {
            val defaults = ReaderPrefsState()
            update {
                it.copy(
                    readerSize = defaults.fontSize.toInt(), readerWeight = defaults.fontWeight,
                    readerIndent = defaults.paragraphIndent, paragraphSpacing = defaults.paragraphSpacing,
                    lineSpacing = defaults.lineHeight, letterSpacing = defaults.letterSpacing, fontFamily = defaults.fontFamily,
                    readerDualMode = defaults.dualPageMode.value, dualPage = defaults.dualPageMode.value != 0,
                    importedReaderSize = null, importedLineSpacing = null,
                )
            }
        },
        onImportFont = ::importFont,
        onClearFont = { clear = true },
    )
}
