package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.novel.export.PdfContent.Role
import com.pixiv.reader.core.novel.export.pdfContents
import com.pixiv.reader.core.novel.export.PdfLayout
import com.pixiv.reader.core.novel.export.PdfPicture
import com.pixiv.reader.core.novel.export.PdfTextStyle
import com.pixiv.reader.core.novel.export.ExportBook
import com.pixiv.reader.core.novel.export.ExportImage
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
        val size = PDRectangle.A4
        PdfLayout<PDPageContentStream, PDType0Font, PDImageXObject>(
            size.width, size.height, fonts, checkActive,
            open = { PDPageContentStream(doc, PDPage(size).also(doc::addPage)) },
            measure = { getStringWidth(it) },
            begin = { x, y -> beginText(); newLineAtOffset(x, y) },
            print = { font, points, text ->
                setFont(font, points)
                showText(text)
            },
            end = PDPageContentStream::endText,
            decode = { bytes, name ->
                try {
                    val image = PDImageXObject.createFromByteArray(doc, bytes, name)
                    PdfPicture(image, image.width, image.height)
                } catch (e: Exception) {
                    null
                }
            },
            draw = { image, x, y, width, height -> drawImage(image, x, y, width, height) },
            missing = "?",
        ).use { pdf ->
            fun style(size: Float, indent: Boolean = false) = PdfTextStyle(
                size, size * 1.65f, if (indent) size * 2 else 0f,
                baselineOffset = size, paragraphGap = size * 0.45f,
            )
            val styles = mapOf(
                Role.TITLE to style(21f), Role.METADATA to style(12f), Role.BODY to style(12f, true),
                Role.HEADING to style(16f), Role.QUOTE to style(11f), Role.SEPARATOR to style(12f),
            )
            val contents = book.pdfContents(images, checkActive, work.title, listOf(work.creator.name), separateSections = false)
            pdf.render(contents.asIterable(), pictureAfter = 12f, style = styles::getValue)
        }
        checkActive()
        doc.save(output)
    }
}
