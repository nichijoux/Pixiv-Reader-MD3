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
import org.tukaani.xz.SeekableInputStream
import org.tukaani.xz.SeekableXZInputStream
import org.tukaani.xz.SingleXZInputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.stream.IntStream

// 一份 Android 字体集同时提供简体、繁体、日文字形，不依赖发行版安装的字体。
internal object TabletTypefaces {
    val latin = FontFamily(
        listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
            Font("fonts/Roboto-Regular.ttf", weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
        },
    )

    private const val RESOURCE = "/fonts/NotoSansCJK-wght-400-900.otf.ttc"
    private var collection: Data? = null

    fun prepare(root: Path, locale: Locale) {
        collection(root.resolve("cjk-cache.ttc"))
        cjk(locale.toLanguageTag(), FontWeight.Normal)
    }

    @Synchronized
    private fun collection(cache: Path? = null): Data =
        collection ?: Data.makeFromBytes(fontBytes(cache)).also { collection = it }

    internal fun fontBytes(cache: Path?): ByteArray {
        val (size, digest) = DataInputStream(checkNotNull(javaClass.getResourceAsStream("$RESOURCE.digest"))).use {
            it.readInt() to it.readBytes()
        }
        val bytes = ByteArray(size)
        fun verified() = MessageDigest.getInstance("SHA-256").digest(bytes).contentEquals(digest)
        fun valid(input: InputStream) = input.readNBytes(bytes, 0, size) == size && input.read() == -1 && verified()
        // 只信任随包发布的摘要，升级和同长度损坏都重新从包内解压。
        if (cache != null && Files.isRegularFile(cache, LinkOption.NOFOLLOW_LINKS)) {
            try {
                if (Files.newInputStream(cache, LinkOption.NOFOLLOW_LINKS).use(::valid)) return bytes
            } catch (_: IOException) {
                // 缓存不可读时仍可使用包内字体。
            }
        }
        val resource = checkNotNull(javaClass.getResource("$RESOURCE.xz")).openConnection()
        val runtime = Runtime.getRuntime()
        val available = runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory()
        if (runtime.availableProcessors() < 3 || available < size * 3L) {
            check(SingleXZInputStream(resource.getInputStream().buffered()).use(::valid))
        } else {
            // JAR 条目已知大小，直接读入目标数组，避免 readAllBytes 先分段再合并出另一份完整的字体包。
            val packed = resource.getInputStream().use { input ->
                val length = resource.contentLength
                if (length <= 0) input.readAllBytes() else ByteArray(length).also {
                    check(input.readNBytes(it, 0, length) == length && input.read() == -1)
                }
            }
            fun decoder() = SeekableXZInputStream(FontStream(packed))
            val blocks = decoder().use { input ->
                check(input.length() == size.toLong())
                input.blockCount
            }
            // 每块使用独立字典，直接写入目标区间。所有任务完成并核对摘要后才发布缓存。
            IntStream.range(0, blocks).parallel().forEach { block ->
                decoder().use { input ->
                    val offset = input.getBlockPos(block).toInt()
                    val length = input.getBlockSize(block).toInt()
                    input.seekToBlock(block)
                    check(input.readNBytes(bytes, offset, length) == length)
                }
            }
            check(verified())
        }
        if (cache != null) try {
            val temp = Files.createTempFile(cache.toAbsolutePath().parent, "cjk-", ".tmp")
            try {
                Files.write(temp, bytes)
                Files.move(temp, cache, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temp)
            }
        } catch (_: IOException) {
            // 只读目录或不支持原子替换的文件系统只使用内存副本。
        }
        return bytes
    }

    private class FontStream(private val packed: ByteArray) : SeekableInputStream() {
        private val input = packed.inputStream()
        override fun length() = packed.size.toLong()
        override fun position() = length() - input.available()
        override fun seek(pos: Long) {
            input.reset()
            input.skipNBytes(pos)
        }
        override fun read() = input.read()
        override fun read(buffer: ByteArray, offset: Int, len: Int) = input.read(buffer, offset, len)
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
            val base = faces.computeIfAbsent(index) { checkNotNull(FontMgr.default.makeFromData(collection(), it)) }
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
