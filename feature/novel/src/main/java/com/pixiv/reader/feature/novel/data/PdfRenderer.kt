package com.pixiv.reader.feature.novel.data

import com.pixiv.reader.core.novel.export.PdfLayout
import com.pixiv.reader.core.novel.export.PdfPicture
import com.pixiv.reader.core.novel.export.PdfTextStyle
import android.content.Context
import android.util.Log
import com.tom_roush.fontbox.ttf.TTFParser
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.File
import java.io.RandomAccessFile

internal object PdfFonts {

    private fun isFontFile(name: String) =
        name.endsWith(".ttf") || name.endsWith(".otf") || name.endsWith(".ttc")

    fun systemSymbolCandidates(fontsDir: File): List<File> {
        val files = fontsDir.listFiles() ?: return emptyList()
        return files.filter { f ->
            if (!f.isFile || !isFontFile(f.name.lowercase())) return@filter false
            val name = f.name.lowercase()
            name.contains("symbol") || (name.contains("emoji") && !name.contains("color"))
        }.sortedBy { it.name }
    }

    fun systemCjkCandidates(fontsDir: File): List<File> {
        val files = fontsDir.listFiles() ?: return emptyList()
        return files.filter { f ->
            if (!f.isFile || !isFontFile(f.name.lowercase())) return@filter false
            val name = f.name.lowercase()
            if (name.contains("symbol") || name.contains("emoji") || name.contains("color")) {
                return@filter false
            }
            if (hasCffTable(f)) return@filter false
            hasCjkGlyph(f)
        }.sortedWith(compareBy({ !it.name.lowercase().contains("droid") }, { it.name }))
    }

    /** 检查 cmap 是否同时覆盖汉字（U+4E00）与平假名（U+3042）。 */
    fun hasCjkGlyph(file: File): Boolean = runCatching {
        val ttf = TTFParser().parse(file)
        ttf.use { ttf ->
            val cmap = ttf.unicodeCmapLookup ?: return@runCatching false
            cmap.getGlyphId(0x4E00) != 0 && cmap.getGlyphId(0x3042) != 0
        }
    }.getOrDefault(false)

    /** pdfbox-android 仅支持嵌入 glyf（TrueType）轮廓，CFF/OTF 字体在 save 阶段会抛异常；TTC 与解析失败保守跳过。 */
    fun hasCffTable(file: File): Boolean = try {
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(0)
            val tag0 = ByteArray(4)
            raf.readFully(tag0)
            if (tag0.decodeToString() == "ttcf") return true
            raf.seek(4)
            val numTables = raf.readUnsignedShort()
            for (i in 0 until numTables) {
                raf.seek(12L + i * 16L)
                val tag = ByteArray(4)
                raf.readFully(tag)
                if (tag.decodeToString() == "CFF ") return true
            }
            false
        }
    } catch (_: Exception) {
        true
    }
}

internal data class PdfLayoutSettings(
    val fontSize: Float,
    val lineHeightMultiplier: Float,
    val indentCount: Int,
    val paragraphSpacingEm: Float,
)

internal sealed class PdfContent {
    data class Text(val text: String, val indent: Boolean) : PdfContent()
    data class Picture(val bytes: ByteArray, val mime: String) : PdfContent() {

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as Picture

            if (!bytes.contentEquals(other.bytes)) return false
            if (mime != other.mime) return false

            return true
        }

        override fun hashCode(): Int {
            var result = bytes.contentHashCode()
            result = 31 * result + mime.hashCode()
            return result
        }
    }
}

internal object PdfRenderer {

    private const val TAG = "PdfRenderer"

    private const val ASSET_CJK_FONT = "pdf_fonts/DroidSansFallbackFull.ttf"

    private const val ASSET_SYMBOL_FONT = "pdf_fonts/DejaVuSans.ttf"

    @Volatile
    private var cachedCjkCandidates: List<File>? = null

    fun buildPdf(
        context: Context,
        contents: List<PdfContent>,
        layout: PdfLayoutSettings
    ): ByteArray = ByteArrayOutputStream().apply { writePdf(context, contents, layout, this) }.toByteArray()

    fun writePdf(
        context: Context,
        contents: List<PdfContent>,
        layout: PdfLayoutSettings,
        output: OutputStream,
        checkActive: () -> Unit = {},
    ) {
        checkActive()
        // pdfbox-android 的 cmap/afm 在 assets 中，加载字体前必须初始化（重复调用幂等），否则报 cmap/afm not found
        PDFBoxResourceLoader.init(context)
        val doc = PDDocument()
        doc.use { doc ->
            val fonts = loadPdfFonts(context, doc)
            if (fonts.isEmpty()) {
                Log.w(TAG, "buildPdf 无可用系统中文字体，退化为 Helvetica（中文将不显示）")
            } else {
                Log.d(
                    TAG,
                    "buildPdf 使用字体 [${
                        fonts.joinToString(", ") {
                            runCatching { it.name }.getOrDefault("?")
                        }
                    }]，开始渲染内容块=${contents.size}"
                )
            }
            renderPdf(doc, fonts, contents, layout, checkActive)
            checkActive()
            doc.save(output)
        }
    }

    /** 按优先级加载字体（系统 glyf CJK → 打包 CJK → 打包符号 → 系统 glyf 符号），渲染时逐字符取首个可编码字体；全失败返回空列表退化 Helvetica。 */
    private fun loadPdfFonts(context: Context, doc: PDDocument): List<PDFont> {
        val fonts = mutableListOf<PDFont>()
        val systemCjk = cachedCjkCandidates ?: PdfFonts.systemCjkCandidates(File("/system/fonts"))
            .also { cachedCjkCandidates = it }
        for (file in systemCjk) {
            val result = runCatching { file.inputStream().use { PDType0Font.load(doc, it, true) } }
            if (result.isSuccess) {
                Log.d(
                    TAG,
                    "系统 CJK 字体加载成功 path=${file.path} font=${
                        runCatching { result.getOrThrow().name }.getOrDefault("?")
                    }"
                )
                fonts += result.getOrThrow()
                break
            }
            Log.w(TAG, "系统 CJK 字体加载失败 path=${file.path}", result.exceptionOrNull())
        }
        for ((asset, desc) in listOf(
            ASSET_CJK_FONT to "打包中文字体",
            ASSET_SYMBOL_FONT to "打包符号字体",
        )) {
            runCatching { context.assets.open(asset).use { PDType0Font.load(doc, it, true) } }
                .onSuccess {
                    Log.d(
                        TAG,
                        "${desc}加载成功 $asset font=${runCatching { it.name }.getOrDefault("?")}"
                    )
                    fonts += it
                }
                .onFailure { e -> Log.w(TAG, "${desc}加载失败 $asset", e) }
        }
        for (file in PdfFonts.systemSymbolCandidates(File("/system/fonts"))) {
            if (PdfFonts.hasCffTable(file)) {
                Log.d(TAG, "跳过 CFF 轮廓符号字体 path=${file.path}")
                continue
            }
            runCatching { file.inputStream().use { PDType0Font.load(doc, it, true) } }
                .onSuccess {
                    Log.d(
                        TAG,
                        "系统符号字体加载成功 path=${file.path} font=${
                            runCatching { it.name }.getOrDefault("?")
                        }"
                    )
                    fonts += it
                }
                .onFailure { e -> Log.w(TAG, "系统符号字体加载失败 path=${file.path}", e) }
        }
        if (fonts.isEmpty()) Log.w(TAG, "无可用字体，退化为 Helvetica")
        return fonts
    }

    internal fun renderPdf(
        doc: PDDocument,
        fonts: List<PDFont>,
        contents: List<PdfContent>,
        layout: PdfLayoutSettings,
        checkActive: () -> Unit = {},
    ) {
        val fontSize = layout.fontSize
        val leading = fontSize * layout.lineHeightMultiplier
        val gap = fontSize * layout.paragraphSpacingEm
        val plain = PdfTextStyle(fontSize, leading, blankGap = gap)
        val body = PdfTextStyle(fontSize, leading, fontSize * layout.indentCount, blankGap = gap)
        val size = PDRectangle.A4
        PdfLayout<PDPageContentStream, PDFont, PDImageXObject>(
            size.width, size.height, fonts.ifEmpty { listOf(PDType1Font.HELVETICA) }, checkActive,
            open = { PDPageContentStream(doc, PDPage(size).also(doc::addPage)) },
            measure = { getStringWidth(it) },
            begin = { x, y -> beginText(); newLineAtOffset(x, y) },
            print = { font, points, text ->
                setFont(font, points)
                try {
                    showText(text)
                } catch (e: Exception) {
                    Log.w(TAG, "跳过无法绘制的片段，长度=${text.length}", e)
                }
            },
            end = PDPageContentStream::endText,
            decode = { bytes, name ->
                try {
                    val image = PDImageXObject.createFromByteArray(doc, bytes, name)
                    PdfPicture(image, image.width, image.height)
                } catch (e: Exception) {
                    Log.w(TAG, "跳过无法内嵌的图片，类型=$name", e)
                    null
                }
            },
            draw = { image, x, y, width, height -> drawImage(image, x, y, width, height) },
        ).use { pdf ->
            for (item in contents) {
                when (item) {
                    is PdfContent.Text -> pdf.paragraph(item.text, if (item.indent) body else plain)
                    is PdfContent.Picture -> pdf.picture(item.bytes, item.mime, before = gap.coerceAtLeast(0f), after = leading)
                }
            }
        }
    }
}
