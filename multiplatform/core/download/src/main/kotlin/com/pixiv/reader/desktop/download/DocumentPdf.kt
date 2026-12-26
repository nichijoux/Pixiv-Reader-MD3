package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.novel.export.PdfLayout
import com.pixiv.reader.core.novel.export.PdfPicture
import com.pixiv.reader.core.novel.export.PdfTextStyle
import com.pixiv.reader.core.novel.export.ExportBook
import com.pixiv.reader.core.novel.export.forEachPdfBlock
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
            fun paragraph(text: String, size: Float, indent: Boolean = false) {
                pdf.paragraph(text, PdfTextStyle(
                    size, size * 1.65f, if (indent) size * 2 else 0f,
                    baselineOffset = size, paragraphGap = size * 0.45f,
                ))
            }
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
                picture = { image -> pdf.picture(image.bytes, image.ref, after = 12f) },
            )
        }
        checkActive()
        doc.save(output)
    }
}
