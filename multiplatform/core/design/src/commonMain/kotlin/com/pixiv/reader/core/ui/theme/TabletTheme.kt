package com.pixiv.reader.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontFamily
import com.pixiv.reader.shared.design.LocalTabletFonts
import com.pixiv.reader.core.ui.component.detail.ReverseSearchMenuItems
import com.pixiv.reader.shared.design.PixivImage

// 正文字体设置独立于界面字阶，缺失中日文字形时才启用后备字体。
val LocalCjkFallback = staticCompositionLocalOf<FontFamily?> { null }

@Composable
fun PixivReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val fonts = LocalTabletFonts.current
    val type = remember(fonts) {
        if (fonts == null) Typography else Typography.copy(
            displayLarge = Typography.displayLarge.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            displayMedium = Typography.displayMedium.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            displaySmall = Typography.displaySmall.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            headlineLarge = Typography.headlineLarge.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            headlineMedium = Typography.headlineMedium.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            headlineSmall = Typography.headlineSmall.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            titleLarge = Typography.titleLarge.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            titleMedium = Typography.titleMedium.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            titleSmall = Typography.titleSmall.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            bodyLarge = Typography.bodyLarge.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            bodyMedium = Typography.bodyMedium.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            bodySmall = Typography.bodySmall.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            labelLarge = Typography.labelLarge.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            labelMedium = Typography.labelMedium.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            labelSmall = Typography.labelSmall.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
        )
    }

    PixivTheme(
        darkTheme = darkTheme,
        typography = type,
        image = { url, description, modifier, scale, progress, transparent, loaded, failed ->
            PixivImage(
                url = url, contentDescription = description, modifier = modifier,
                contentScale = scale, showProgress = progress, onLoaded = loaded, onFailed = failed,
                transparent = transparent,
            )
        },
        reverseSearch = { url, dismiss, enabled -> ReverseSearchMenuItems(url, dismiss, enabled) },
        content = content,
    )
}
