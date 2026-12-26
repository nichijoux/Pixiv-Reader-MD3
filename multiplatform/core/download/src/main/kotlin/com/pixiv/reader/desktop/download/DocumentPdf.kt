package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.novel.export.ExportBook
import com.pixiv.reader.core.novel.export.forEachPdfBlock
import com.pixiv.reader.core.novel.export.pdfImageScale
import com.pixiv.reader.core.novel.export.ExportImage
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.shared.Work
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDType0Font
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.OutputStream

internal fun writePdf(
    work: Work,
    book: ExportBook,
    images: List<ExportImage?>,
    output: OutputStream,
    checkActive: () -> Unit,
) {
    PDDocument().use { doc ->
        doc.documentInformation.title = work.title
        doc.documentInformation.author = work.creator.name
        val fonts = listOf("DejaVuSans.ttf", "DroidSansFallbackFull.ttf").map { name ->
            requireNotNull(ExportImage::class.java.getResourceAsStream("/pdf_fonts/$name")).use {
                PDType0Font.load(doc, it, true)
            }
        }
        val margin = 50f
        val width = PDRectangle.A4.width - 2 * margin
        val height = PDRectangle.A4.height - 2 * margin
        var y = 0f
        var stream: PDPageContentStream? = null
        val glyphs = mutableMapOf<Int, Triple<PDType0Font, Float, String>>()

        fun page(required: Float): PDPageContentStream {
            if (y - required < margin) {
                stream?.close()
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                stream = PDPageContentStream(doc, page)
                y = PDRectangle.A4.height - margin
            }
            return checkNotNull(stream)
        }

        fun paragraph(text: String, size: Float, indent: Boolean = false) {
            var x = if (indent) size * 2 else 0f
            val lines = mutableListOf<Pair<PDType0Font, StringBuilder>>()
            var origin = x
            val leading = size * 1.65f
            fun flush() {
                val out = page(leading)
                out.beginText()
                out.newLineAtOffset(margin + origin, y - size)
                for ((font, value) in lines) {
                    out.setFont(font, size)
                    out.showText(value.toString())
                }
                out.endText()
                lines.clear()
                y -= leading
                origin = 0f
                x = 0f
            }
            var i = 0
            while (i < text.length) {
                if (i % 1024 == 0) checkActive()
                val point = text.codePointAt(i)
                i += Character.charCount(point)
                if (point == 10) { flush(); continue }
                if (Character.isISOControl(point)) continue
                val (font, advance, value) = glyphs.getOrPut(point) {
                    val char = Character.toString(point)
                    fonts.firstNotNullOfOrNull { candidate ->
                        runCatching { Triple(candidate, candidate.getStringWidth(char) / 1000f, char) }.getOrNull()
                    } ?: Triple(fonts.first(), 0.6f, "?")
                }
                if (x + advance * size > width) flush()
                if (lines.lastOrNull()?.first !== font) lines += font to StringBuilder()
                lines.last().second.append(value)
                x += advance * size
            }
            if (lines.isNotEmpty()) flush()
            y -= size * 0.45f
        }

        try {
            paragraph(work.title, 21f)
            paragraph(work.creator.name, 12f)
            book.forEachPdfBlock(
                images, checkActive,
                text = { block ->
                    when (block) {
                        is NovelBlock.Paragraph -> paragraph(block.text, 12f, true)
                        is NovelBlock.Quote -> paragraph(block.text, 11f)
                        is NovelBlock.Heading -> paragraph(block.text, 16f)
                        is NovelBlock.Separator -> paragraph(block.symbol, 12f)
                        is NovelBlock.Image -> Unit
                    }
                },
                picture = { image ->
                    val obj = try {
                        PDImageXObject.createFromByteArray(doc, image.bytes, image.ref)
                    } catch (_: Exception) {
                        return@forEachPdfBlock
                    }
                    val scale = pdfImageScale(obj.width, obj.height, width, height)
                    if (scale > 0f) {
                        val h = obj.height * scale
                        page(h).drawImage(obj, margin, y - h, obj.width * scale, h)
                        y -= h + 12f
                    }
                },
            )
        } finally {
            stream?.close()
        }
        checkActive()
        doc.save(output)
    }
}
