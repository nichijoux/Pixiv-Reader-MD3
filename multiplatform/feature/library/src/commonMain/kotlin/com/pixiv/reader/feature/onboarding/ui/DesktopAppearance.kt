package com.pixiv.reader.feature.onboarding.ui

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import com.pixiv.reader.core.common.config.AppLanguage
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.feature.onboarding.images.*
import com.pixiv.reader.shared.design.LocalPreviewLanguage
import com.pixiv.reader.shared.design.LocalSystemLanguage
import org.jetbrains.compose.resources.painterResource

internal object DesktopAppearance : AppearanceHost {
    @Composable
    override fun window(): AppearanceWindow {
        val size = LocalWindowInfo.current.containerSize
        return AppearanceWindow((size.width / LocalDensity.current.density).toInt(), size.width > size.height, false)
    }

    @Composable
    override fun Language(language: String, content: @Composable () -> Unit) {
        val selected = if (language == AppLanguage.SYSTEM) LocalSystemLanguage.current else language
        CompositionLocalProvider(LocalPreviewLanguage provides selected, content = content)
    }

    // Windows 和 Linux 沿用平板的固定配色，不展示系统动态色选项。
    @Composable
    override fun Theme(darkTheme: Boolean, dynamicColor: Boolean, content: @Composable () -> Unit) {
        PixivReaderTheme(darkTheme = darkTheme, content = content)
    }

    @Composable
    override fun Artwork(cover: AppearanceCover, title: String, modifier: Modifier) {
        val art = when (cover) {
            AppearanceCover.DAWN -> Res.drawable.preview_illust_dawn
            AppearanceCover.STARLIGHT -> Res.drawable.preview_illust_starlight
        }
        Image(painterResource(art), title, modifier, contentScale = ContentScale.Crop)
    }

    @Composable
    override fun count(value: Int): String {
        val language = LocalPreviewLanguage.current.orEmpty()
        return if (value >= 1000 && (language.startsWith("ja") || language.startsWith("en"))) {
            val tenths = (value + 50) / 100
            (tenths / 10).toString() + (if (tenths % 10 != 0) ".${tenths % 10}" else "") + "K"
        } else value.toString()
    }
}
