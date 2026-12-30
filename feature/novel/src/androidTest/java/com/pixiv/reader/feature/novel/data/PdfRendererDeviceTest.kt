package com.pixiv.reader.feature.novel.data

import com.pixiv.reader.core.novel.export.PdfContent
import com.pixiv.reader.core.novel.export.PdfContent.Role
import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfRendererDeviceTest {
    // PDFBox 通过 Android BitmapFactory 读取 JPEG 宽高，宿主 JVM 的空实现会返回 0。
    @Test fun productionRendererWrapsCjkAndKeepsTallImageBetweenParagraphs() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val title = "长标题晨光与星空".repeat(48)
        val bitmap = Bitmap.createBitmap(100, 2400, Bitmap.Config.ARGB_8888)
        val picture = try {
            ByteArrayOutputStream().apply {
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, this))
            }.toByteArray()
        } finally {
            bitmap.recycle()
        }
        val bytes = ByteArrayOutputStream().apply {
            PdfRenderer.writePdf(context, listOf(
                PdfContent.Text(title, Role.TITLE),
                PdfContent.Text("长图之前", Role.BODY),
                PdfContent.Picture(picture, "image/jpeg"),
                PdfContent.Text("长图之后", Role.BODY),
            ), PdfLayoutSettings(16f, 1.75f, 2, 0.3f), this)
        }.toByteArray()
        PDDocument.load(bytes).use { doc ->
            assertTrue("实际页数 ${doc.numberOfPages}", doc.numberOfPages >= 3)
            assertEquals(1, doc.pages.sumOf { it.resources.xObjectNames.count() })
            val page = doc.pages.single { it.resources.xObjectNames.any() }
            val embedded = page.resources.getXObject(page.resources.xObjectNames.single()) as PDImageXObject
            assertEquals(100, embedded.width)
            assertEquals(2400, embedded.height)
            val text = PDFTextStripper().getText(doc).filterNot(Char::isWhitespace)
            assertTrue(text.contains(title))
            assertTrue(text.indexOf("长图之前") in 0 until text.indexOf("长图之后"))
        }
    }
}
