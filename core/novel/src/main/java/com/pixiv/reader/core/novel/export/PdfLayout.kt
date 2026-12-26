package com.pixiv.reader.core.novel.export

import java.io.Closeable

class PdfTextStyle(
    val size: Float,
    val leading: Float,
    val indent: Float = 0f,
    val baselineOffset: Float = 0f,
    val blankGap: Float? = null,
    val paragraphGap: Float = 0f,
)

class PdfPicture<I>(val image: I, val width: Int, val height: Int)

/** 两个 PDFBox 实现分别提供字形测量和绘制指令。游标从页顶向下走，图片和文字共用一条分页边界。 */
class PdfLayout<P : Closeable, F : Any, I>(
    pageWidth: Float,
    pageHeight: Float,
    private val fonts: List<F>,
    private val checkActive: () -> Unit,
    private val open: () -> P,
    private val measure: F.(String) -> Float,
    private val begin: P.(x: Float, y: Float) -> Unit,
    private val print: P.(F, Float, String) -> Unit,
    private val end: P.() -> Unit,
    private val decode: (ByteArray, String) -> PdfPicture<I>?,
    private val draw: P.(I, Float, Float, Float, Float) -> Unit,
    private val missing: String? = null,
) : Closeable {
    private class Glyph<F>(val font: F, val text: String, val width: Float)

    private val glyphs = mutableMapOf<Int, Glyph<F>?>()
    private val margin = 50f
    private val width = pageWidth - margin * 2
    private val top = pageHeight - margin
    private var page: P? = null
    private var y = top
    private var first = true

    private fun reserve(height: Float): P {
        if (y - height < margin) {
            close()
            y = top
        }
        return page ?: open().also { page = it }
    }

    private fun glyph(point: Int): Glyph<F>? {
        if (point in glyphs) return glyphs[point]
        val char = String(Character.toChars(point))
        val found = fonts.firstNotNullOfOrNull { font ->
            try {
                Glyph(font, char, font.measure(char) / 1000f)
            } catch (_: Exception) {
                null
            }
        } ?: missing?.let { Glyph(fonts.first(), it, 0.6f) }
        glyphs[point] = found
        return found
    }

    fun paragraph(text: String, style: PdfTextStyle) {
        checkActive()
        var indent = if (first) 0f else style.indent
        val runs = mutableListOf<Pair<F, StringBuilder>>()
        var advance = 0f

        fun flush() {
            val stream = reserve(style.leading)
            if (runs.isNotEmpty()) {
                stream.begin(margin + indent, y - style.baselineOffset)
                try {
                    for ((font, value) in runs) stream.print(font, style.size, value.toString())
                } finally {
                    stream.end()
                }
                runs.clear()
            }
            y -= style.leading
            indent = 0f
            advance = 0f
            first = false
        }

        // 按 Unicode 码点选字体，仅保留当前行的连续同字体片段。
        var start = 0
        while (start <= text.length) {
            val lineEnd = text.indexOf('\n', start).let { if (it == -1) text.length else it }
            if (style.blankGap != null && text.substring(start, lineEnd).isBlank()) {
                if (style.blankGap > 0f) {
                    reserve(style.blankGap)
                    y -= style.blankGap
                }
                indent = if (first) 0f else style.indent
            } else {
                var offset = start
                var checked = 0
                while (offset < lineEnd) {
                    if (checked++ % 1024 == 0) checkActive()
                    val point = text.codePointAt(offset)
                    offset += Character.charCount(point)
                    if (Character.isISOControl(point)) continue
                    val glyph = glyph(point) ?: continue
                    val next = glyph.width * style.size
                    if (runs.isNotEmpty() && advance + next > (width - indent).coerceAtLeast(style.size)) flush()
                    if (runs.lastOrNull()?.first !== glyph.font) runs += glyph.font to StringBuilder()
                    runs.last().second.append(glyph.text)
                    advance += next
                }
                if (runs.isNotEmpty() || lineEnd < text.length || style.blankGap != null) flush()
            }
            start = lineEnd + 1
        }
        y -= style.paragraphGap
    }

    fun render(
        contents: Iterable<PdfContent>,
        pictureBefore: Float = 0f,
        pictureAfter: Float,
        style: (PdfContent.Role) -> PdfTextStyle,
    ) {
        for (item in contents) {
            checkActive()
            when (item) {
                is PdfContent.Text -> paragraph(item.text, style(item.role))
                is PdfContent.Picture -> picture(item.bytes, item.mime, pictureBefore, pictureAfter)
            }
        }
    }

    fun picture(bytes: ByteArray, name: String, before: Float = 0f, after: Float) {
        checkActive()
        val image = decode(bytes, name) ?: return
        val scale = pdfImageScale(image.width, image.height, width, top - margin)
        if (scale <= 0f) return
        val height = image.height * scale
        y -= before
        val stream = reserve(height)
        stream.draw(image.image, margin, y - height, image.width * scale, height)
        y -= height + after
    }

    override fun close() {
        val previous = page
        page = null
        previous?.close()
    }
}
