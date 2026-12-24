package com.pixiv.reader.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.FontHinting
import androidx.compose.ui.text.FontRasterizationSettings
import androidx.compose.ui.text.FontSmoothing
import androidx.compose.ui.text.PlatformParagraphStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.platform.Typeface
import com.pixiv.reader.core.ui.theme.LocalCjkFallback
import com.pixiv.reader.shared.design.LocalTabletFonts
import com.pixiv.reader.shared.design.TabletFonts
import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr
import org.tukaani.xz.SingleXZInputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

// 一份 Android 字体集同时提供简体、繁体、日文字形，不依赖发行版安装的字体。
internal object TabletTypefaces {
    val latin = FontFamily(
        listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
            Font("fonts/Roboto-Regular.ttf", weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
        },
    )

    private val collection by lazy {
        val resource = checkNotNull(javaClass.getResourceAsStream("/fonts/NotoSansCJK-wght-400-900.otf.ttc.xz"))
        resource.use {
            SingleXZInputStream(it.buffered()).use { input ->
                // 一次分配，避免解码时反复扩容和复制整个字体集。
                val bytes = ByteArray(32_355_424)
                check(input.readNBytes(bytes, 0, bytes.size) == bytes.size && input.read() == -1)
                Data.makeFromBytes(bytes)
            }
        }
    }
    private val faces = ConcurrentHashMap<Int, org.jetbrains.skia.Typeface>()
    private val families = ConcurrentHashMap<Pair<Int, Int>, FontFamily>()

    fun cjk(language: String, weight: FontWeight): FontFamily {
        val index = when {
            language.startsWith("ja") -> 0
            language.startsWith("ko") -> 1
            language.startsWith("zh-TW") || language.startsWith("zh-Hant") ||
                language.startsWith("zh-HK") || language.startsWith("zh-MO") -> 3
            else -> 2
        }
        // 仅缓存界面实际使用的字重，共用字体数据，不为每个标签重复解码字体集。
        val value = weight.weight.coerceIn(400, 900) / 100 * 100
        return families.computeIfAbsent(index to value) {
            val base = faces.computeIfAbsent(index) { checkNotNull(FontMgr.default.makeFromData(collection, it)) }
            val face = if (value == 400) base else base.makeClone(
                arrayOf(org.jetbrains.skia.FontVariation("wght", value.toFloat())), index,
            )
            FontFamily(Typeface(face, "NotoSansCJK-$index-$value"))
        }
    }

    @OptIn(ExperimentalTextApi::class)
    val rasterization = PlatformTextStyle(null, PlatformParagraphStyle(
        FontRasterizationSettings(FontSmoothing.AntiAlias, FontHinting.Slight, subpixelPositioning = false, autoHintingForced = false),
    ))
}

@Composable
internal fun ProvideTabletFonts(locale: Locale = Locale.getDefault(), content: @Composable () -> Unit) {
    val fonts = remember(locale) {
        TabletFonts(locale.toLanguageTag(), TabletTypefaces.latin, TabletTypefaces.rasterization, TabletTypefaces::cjk)
    }
    val readerFallback = remember(fonts) {
        if (java.awt.Font("Dialog", java.awt.Font.PLAIN, 14).canDisplayUpTo("简体龙繁體龍臺灣漢字あア「。」髙吉𠮷") < 0) null
        else fonts.cjk(fonts.language, FontWeight.Normal)
    }
    CompositionLocalProvider(LocalTabletFonts provides fonts, LocalCjkFallback provides readerFallback, content = content)
}
