package com.pixiv.reader.app

import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.fontbox.cmap.CMapParser
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfAssetsDeviceTest {
    // 模块测试使用原始字体，只有应用 APK 同时包含打包资源和经过适配的 PDFBox 入口。
    @Test fun pdfBoxLoadsEmbeddedGlyphsAndPredefinedMapsFromTheApp() {
        PDFBoxResourceLoader.init(InstrumentationRegistry.getInstrumentation().targetContext)
        PDDocument().use { doc ->
            fun font(name: String) = PDFBoxResourceLoader.getStream("pdf_fonts/$name.ttf").use {
                PDType0Font.load(doc, it, true)
            }
            assertTrue(font("DroidSansFallbackFull").encode("简體かな").isNotEmpty())
            assertTrue(font("DejaVuSans").encode("❤★").isNotEmpty())
        }
        assertTrue(CMapParser().parsePredefined("UniJIS-UTF16-H").toCID('あ'.code) > 0)
        assertTrue(CMapParser().parsePredefined("Adobe-GB1-UCS2").hasUnicodeMappings())
    }
}
