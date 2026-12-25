package com.pixiv.reader.testing

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.parser.MarkdownNovelParser
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.w3c.dom.Element

internal object ExportSamples {
    const val series = "海 & 空"
    const val author = "Sora"
    const val caption = "A < B"
    const val imageUrl = "https://example.invalid/art.png"
    val png = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
    )
    private val first = MarkdownNovelParser.parse("海辺 <夜>\n> 引用")
    val chapters = listOf(
        "第一卷 潮" to first.copy(blocks = first.blocks + listOf(
            NovelBlock.Image("https://example.invalid/missing.png"), NovelBlock.Image(imageUrl),
        )),
        "第一章 晨" to MarkdownNovelParser.parse("### 小节\n雪 & 星"),
    )

    // 旧版系列首行有差异，正文、空行和缺图后的插图位置应一致。
    fun assertText(title: String, txt: String, markdown: String) {
        assertEquals(
            "$title\n作者：Sora\n系列：海 & 空\n简介：A < B\n\n" +
                "第一卷 潮\n海辺 <夜>\n> 引用\n\n第一章 晨\n\n小节\n\n雪 & 星\n\n",
            txt,
        )
        val base64 = Base64.getEncoder().encodeToString(png)
        assertEquals(
            "# $title\n> 作者：Sora\n> 系列：海 & 空\n> 简介：A < B\n\n" +
                "---\n## 第一卷 潮\n---\n海辺 <夜>\n> 引用\n![插图](data:image/png;base64,$base64)\n\n" +
                "---\n## 第一章 晨\n---\n### 小节\n雪 & 星\n\n",
            markdown,
        )
    }

    private fun entries(bytes: ByteArray) = ZipInputStream(bytes.inputStream()).use { zip ->
        val parts = linkedMapOf<String, ByteArray>()
        while (true) {
            val entry = zip.nextEntry ?: break
            if (entry.name == "mimetype") {
                assertEquals(ZipEntry.STORED, entry.method)
                assertEquals(0x2cab616fL, entry.crc)
            }
            assertNull(entry.name, parts.put(entry.name, zip.readBytes()))
        }
        parts
    }

    private fun ByteArray.elements(tag: String): List<Element> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val nodes = factory.newDocumentBuilder().parse(inputStream()).getElementsByTagName(tag)
        return List(nodes.length) { nodes.item(it) as Element }
    }

    fun assertEpub(bytes: ByteArray) {
        val parts = entries(bytes)
        assertEquals(
            listOf("mimetype", "META-INF/container.xml", "OEBPS/Images/img_0_1.png", "OEBPS/content.opf",
                "OEBPS/nav.xhtml", "OEBPS/toc.ncx", "OEBPS/Styles/Main.css", "OEBPS/Text/Section0.xhtml",
                "OEBPS/Text/Section1.xhtml", "OEBPS/Text/Section2.xhtml"),
            parts.keys.toList(),
        )
        assertEquals("application/epub+zip", parts.getValue("mimetype").decodeToString())
        assertArrayEquals(png, parts.getValue("OEBPS/Images/img_0_1.png"))
        fun text(name: String) = parts.getValue("OEBPS/$name").decodeToString()
        val opf = text("content.opf")
        assertTrue(opf.contains("<dc:title>海 &amp; 空</dc:title>"))
        assertTrue(opf.contains("""href="Images/img_0_1.png""""))
        val spine = parts.getValue("OEBPS/content.opf").elements("itemref")
        assertEquals(listOf("Section0.xhtml", "Section1.xhtml", "Section2.xhtml"), spine.map { it.getAttribute("idref") })
        val nav = text("nav.xhtml")
        assertTrue(nav.indexOf("第一卷 潮") in 0 until nav.indexOf("第一章 晨"))
        val first = text("Text/Section1.xhtml")
        assertTrue(first.contains("海辺 &lt;夜&gt;"))
        assertFalse(first.contains("img_0_0"))
        assertTrue(first.contains("../Images/img_0_1.png"))
        assertTrue(text("Text/Section2.xhtml").contains("雪 &amp; 星"))
    }

    fun assertDocx(bytes: ByteArray, image: String) {
        val parts = entries(bytes)
        assertEquals(
            listOf("[Content_Types].xml", "_rels/.rels", "word/document.xml", "word/_rels/document.xml.rels",
                "word/styles.xml", "word/media/$image"),
            parts.keys.toList(),
        )
        assertArrayEquals(png, parts.getValue("word/media/$image"))
        val rels = parts.getValue("word/_rels/document.xml.rels").elements("Relationship")
        assertEquals("media/$image", rels.single { it.getAttribute("Id") == "rId2" }.getAttribute("Target"))
        val xml = parts.getValue("word/document.xml").decodeToString()
        val order = listOf("海 &amp; 空", "Heading1", "第一卷 潮", "海辺 &lt;夜&gt;", """r:embed="rId2"""",
            "Heading2", "第一章 晨", "雪 &amp; 星").map(xml::indexOf)
        assertTrue(order.first() >= 0 && order.zipWithNext().all { (a, b) -> a < b })
        val embeds = parts.getValue("word/document.xml").elements("a:blip")
        assertEquals(listOf("rId2"), embeds.map { it.getAttribute("r:embed") })
    }
}
