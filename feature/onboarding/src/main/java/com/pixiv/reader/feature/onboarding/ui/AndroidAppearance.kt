package com.pixiv.reader.feature.onboarding.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import com.pixiv.reader.core.common.config.localeFor
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.feature.onboarding.R
import com.pixiv.reader.shared.design.LocalPreviewLanguage

/** Coil 2 ResourceUriFetcher 要求的 `android.resource://<package>/<resId>` 数值资源 URI。 */
internal fun localDrawableResourceUri(packageName: String, @DrawableRes resId: Int): String =
    "android.resource://$packageName/$resId"

private fun Context.drawableUri(@DrawableRes resId: Int): String =
    localDrawableResourceUri(packageName, resId)

object AndroidAppearance : AppearanceHost {
    @Composable
    override fun window(): AppearanceWindow {
        val configuration = LocalConfiguration.current
        return AppearanceWindow(
            screenWidthDp = configuration.screenWidthDp,
            landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
                configuration.screenWidthDp > configuration.screenHeightDp,
            dynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        )
    }

    @Composable
    override fun Language(language: String, content: @Composable () -> Unit) {
        val baseContext = LocalContext.current
        val baseConfiguration = LocalConfiguration.current
        // 局部覆盖语言上下文：向导内切语言立即刷新全页与真实预览文案，不触发 Activity 重建也不污染原偏好
        val previewContext = remember(baseContext, baseConfiguration, language) {
            val targetLocale = localeFor(language)
            val config = Configuration(baseConfiguration).apply {
                if (targetLocale != null) {
                    setLocale(targetLocale)
                    setLayoutDirection(targetLocale)
                } else {
                    val systemLocales = Resources.getSystem().configuration.locales
                    setLocales(systemLocales)
                    if (!systemLocales.isEmpty) setLayoutDirection(systemLocales[0])
                }
            }
            baseContext.createConfigurationContext(config)
        }

        CompositionLocalProvider(
            LocalPreviewLanguage provides previewContext.resources.configuration.locales[0].toLanguageTag(),
            LocalContext provides previewContext,
            LocalResources provides previewContext.resources,
            LocalConfiguration provides previewContext.resources.configuration,
            content = content,
        )
    }

    @Composable
    override fun Theme(darkTheme: Boolean, dynamicColor: Boolean, content: @Composable () -> Unit) {
        PixivReaderTheme(darkTheme = darkTheme, dynamicColor = dynamicColor, content = content)
    }

    @Composable
    override fun Artwork(cover: AppearanceCover, title: String, modifier: Modifier) {
        val context = LocalContext.current
        val image = when (cover) {
            AppearanceCover.DAWN -> R.drawable.preview_illust_dawn
            AppearanceCover.STARLIGHT -> R.drawable.preview_illust_starlight
        }
        PixivImage(
            url = remember(context, image) { context.drawableUri(image) },
            contentDescription = title,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    }

    @Composable
    override fun count(value: Int): String = formatCount(value.toLong(), LocalLocale.current.platformLocale)
}
