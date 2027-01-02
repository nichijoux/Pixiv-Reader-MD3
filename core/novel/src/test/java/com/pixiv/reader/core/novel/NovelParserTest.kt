package com.pixiv.reader.core.novel.parser

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.model.assignCharRanges
import com.pixiv.reader.core.novel.model.buildFullText
import com.pixiv.reader.core.novel.model.percentageAt
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelParserTest {
    @Test
    fun emptyTextBlocksStillSeparateVisibleTextAndNonTextBlocksHaveNoOffset() {
        val raw = listOf(
            NovelBlock.Image("a"), NovelBlock.Paragraph(""), NovelBlock.Heading("𠮷", 1),
            NovelBlock.Separator(), NovelBlock.Quote("尾"), NovelBlock.Paragraph(""),
        )
        val doc = NovelDocument.fromBlocks(raw)
        assertEquals("\n𠮷\n尾\n", doc.fullText)
        assertEquals(listOf(0, 0, 1, 0, 4, 6), doc.blocks.map { it.startChar })
        assertEquals(listOf(0, 0, 3, 0, 5, 6), doc.blocks.map { it.endChar })
        assertEquals(assignCharRanges(raw), doc.blocks)
        assertEquals(buildFullText(raw), doc.fullText)
        assertEquals(NovelDocument.EMPTY, NovelDocument.fromBlocks(emptyList()))
        assertEquals("   保留缩进\n结束", TxtNovelParser.parse("   保留缩进 \r\n \n结束  \n").fullText)
    }

    @Test
    fun externalMarkdownKeepsOnlyCaptionsAndRebuildsTextOffsets() {
        val sample = """
            前文
            ![网络图](https://example.invalid/image)
            ![文件图](file:///image)
            ![文档图](content://example/image)
            ![嵌入图](data:image/png;base64,AA==)
            ![](data:image/svg+xml;base64,AA==)
            后文
        """.trimIndent()
        val external = MarkdownNovelParser.parse(sample, imagesAsText = true)
        assertTrue(external.blocks.none { it is NovelBlock.Image })
        assertEquals("前文\n网络图\n文件图\n文档图\n嵌入图\n后文", external.fullText)
        assertEquals(external.fullText.indexOf("后文"), external.blocks.last().startChar)
        assertEquals(external.fullText.length, external.blocks.last().endChar)
        assertEquals(2, MarkdownNovelParser.parse(sample).blocks.filterIsInstance<NovelBlock.Image>().size)
    }

    @Test
    fun shortLatinScriptNovelAndPagedImage() {
        val html = """<script>window.pixiv={"novel":{"text":"Hello [pixivimage:123-2]"}}</script>"""
        val doc = NovelParser.parse(html, mapOf("123-2" to "cover"))
        assertTrue(doc.fullText.contains("Hello"))
        assertEquals("cover", doc.blocks.filterIsInstance<NovelBlock.Image>().single().url)
        assertEquals("Hi", NovelParser.parse("""<script>{"novel":{"text":"Hi","description":"This is longer than the story."}}</script>""").fullText.trim())
    }

    @Test
    fun longParagraphNeverSplitsACodePointAndPrefersPunctuation() {
        val prefix = "文".repeat(NovelParser.MAX_PARAGRAPH_CHARS - 1)
        val end = "𠮷" + "章".repeat(2000) + "。"
        val input = prefix + end + "😊".repeat(501)
        val doc = NovelParser.parse("<div class='novel-content'><p>$input</p></div>")
        assertEquals(listOf(prefix, end, "😊".repeat(501)), doc.blocks.map { (it as NovelBlock.Paragraph).text })
        assertEquals(input, doc.fullText.replace("\n", ""))
        for (block in doc.blocks) {
            assertEquals((block as NovelBlock.Paragraph).text, doc.fullText.substring(block.startChar, block.endChar))
        }
    }

    @Test
    fun `超长文档进度计算不溢出`() {
        val doc = NovelDocument(emptyList(), "", textLength = 50_000_000)
        assertEquals(50, doc.percentageAt(25_000_000))
        assertEquals(100, doc.percentageAt(Int.MAX_VALUE))
    }

    private val structuredHtml = """
        <html><body>
        <div id="wrapper">
          <section class="novel-body">
            <div class="novel-pub-info"><h1>小说标题</h1></div>
            <div class="novel-view">
              <div class="novel-content">
                <p>第一段文字，这里是一些内容。</p>
                <p>第二段文字，<br>里面有软换行。</p>
                <h2>第一章</h2>
                <p>章节正文内容。</p>
                <figure class="novel-image"><img src="https://i.pximg.net/img-original/img/a.jpg" alt="插图"></figure>
                <hr>
                <p>最后一小段。</p>
              </div>
            </div>
          </section>
        </div>
        </body></html>
    """.trimIndent()

    @Test
    fun `解析结构化 HTML 得到段落 标题 图片 分隔线`() {
        val doc = NovelParser.parse(structuredHtml)

        val types = doc.blocks.map { it::class.simpleName }
        assertEquals(listOf("Paragraph", "Paragraph", "Heading", "Paragraph", "Image", "Separator", "Paragraph"), types)

        val first = doc.blocks[0] as NovelBlock.Paragraph
        // 解析层不再硬编码缩进前缀（缩进由阅读器设置 textIndent 控制）
        assertFalse(first.text.startsWith(NovelParser.PARAGRAPH_INDENT))
        assertTrue(first.text.contains("第一段文字"))

        val heading = doc.blocks[2] as NovelBlock.Heading
        assertEquals("第一章", heading.text)
        assertEquals(2, heading.level)

        val image = doc.blocks[4] as NovelBlock.Image
        assertTrue(image.url.contains("i.pximg.net"))
        assertEquals("插图", image.caption)

        val paragraphWithBr = doc.blocks[1] as NovelBlock.Paragraph
        assertTrue(paragraphWithBr.text.contains("里面有软换行"))
    }

    @Test
    fun directParagraphsKeepInlineImagesFigureCaptionsAndDecodedText() {
        val doc = NovelParser.parse("""
            <div class="novel-content">
              <p>前文 &amp; <b>粗体</b><br>换行<script>hidden</script></p>
              <p><img src="inline.jpg"></p>
              <figure><img src="a.jpg"><img src="b.jpg"><figcaption>标题</figcaption></figure>
              <p>后文</p>
            </div>
        """.trimIndent())
        assertEquals("前文 & 粗体 换行\n后文", doc.fullText)
        val images = doc.blocks.filterIsInstance<NovelBlock.Image>()
        assertEquals(listOf("inline.jpg", "a.jpg", "b.jpg"), images.map { it.url })
        assertEquals("标题", images[1].caption)
    }

    @Test fun plainTextOnBothSidesOfImagesAndSeparatorsIsNeverDropped() {
        val html = """<article>前文&amp;<b>示例<img src="a.jpg" alt="图一">中</b><hr>后<br>文[uploadedimage:b.png]</article>"""
        val doc = NovelParser.parse(html, mapOf("b.png" to "b.jpg"))
        assertEquals("前文&示例\n中\n后 文", doc.fullText)
        assertEquals(listOf(
            NovelBlock.Paragraph("前文&示例", 0, 5), NovelBlock.Image("a.jpg", "图一"),
            NovelBlock.Paragraph("中", 6, 7), NovelBlock.Separator(),
            NovelBlock.Paragraph("后 文", 8, 11), NovelBlock.Image("b.jpg"),
        ), doc.blocks)
        assertEquals("甲乙", NovelParser.parse("<article>甲<img>乙</article>").fullText)
    }

    @Test fun unfinishedImageAndHtmlTagsRemainReadableAlongsideClosedOnes() {
        val suffix = "文[uploadedimage:未完<abc".repeat(100)
        val script = """<script>{"text":"<b>题</b><br>[pixivimage:3]$suffix"}</script>"""
        val doc = NovelParser.parse(script)
        assertEquals("题\n$suffix", doc.fullText)
        assertEquals(NovelBlock.Image("pixivimage:3"), doc.blocks[1])
        assertEquals(suffix, NovelParser.parse("""<script>{"text":"$suffix"}</script>""").fullText)
    }

    @Test
    fun inlineImagesSplitTextInReadingOrderEvenInNestedParagraphs() {
        val paragraph = """<p>甲<b>乙<img src="a.jpg" alt="图一"></b>丙<img src="b.jpg">丁[pixivimage:7]尾</p>"""
        for (content in listOf(paragraph, "<section>$paragraph</section>")) {
            val doc = NovelParser.parse("<article>$content</article>")
            assertEquals("甲乙\n丙\n丁\n尾", doc.fullText)
            assertEquals(listOf(
                NovelBlock.Paragraph("甲乙", 0, 2), NovelBlock.Image("a.jpg", "图一"),
                NovelBlock.Paragraph("丙", 3, 4), NovelBlock.Image("b.jpg"),
                NovelBlock.Paragraph("丁", 5, 6), NovelBlock.Image("pixivimage:7"),
                NovelBlock.Paragraph("尾", 7, 8),
            ), doc.blocks)
        }
    }

    @Test
    fun `段落内 br 视为同一段落的软换行`() {
        val doc = NovelParser.parse("<body><div class='novel-content'><p>甲<br>乙</p></div></body>")
        val p = doc.blocks[0] as NovelBlock.Paragraph
        assertTrue(p.text.contains("甲"))
        assertTrue(p.text.contains("乙"))
    }

    @Test
    fun `全文文本按顺序连接且字符区间正确`() {
        val doc = NovelParser.parse(structuredHtml)

        val textBlocks = doc.blocks.filter { it.isTextBlock }
        val expected = textBlocks.joinToString("\n") { block ->
            when (block) {
                is NovelBlock.Paragraph -> block.text
                is NovelBlock.Heading -> block.text
                is NovelBlock.Quote -> block.text
                else -> ""
            }
        }
        assertEquals(expected, doc.fullText)
        assertEquals(expected.length, doc.textLength)

        // 每个文本块的区间必须与全文实际位置一致
        textBlocks.forEach { block ->
            val blockText = when (block) {
                is NovelBlock.Paragraph -> block.text
                is NovelBlock.Heading -> block.text
                is NovelBlock.Quote -> block.text
                else -> ""
            }
            assertEquals(blockText, doc.fullText.substring(block.startChar, block.endChar))
        }

        // 图片/分隔线不占字符区间
        doc.blocks.filter { !it.isTextBlock }.forEach {
            assertEquals(0, it.startChar)
            assertEquals(0, it.endChar)
        }
    }

    @Test
    fun `块区间连续且不重叠`() {
        val doc = NovelParser.parse(structuredHtml)
        val ranges = doc.blocks.filter { it.isTextBlock }.map { it.startChar to it.endChar }
        var cursor = 0
        ranges.forEach { (start, end) ->
            assertEquals(cursor, start)
            assertTrue(end > start)
            cursor = end + 1 // 每个文本块后有一个 \n 分隔符
        }
    }

    @Test
    fun `相邻同文段落保留且图文复合节点只提取一次`() {
        val html = """
            <div class="novel-content"><div class="wrapper">
              <figure><img src="https://example.com/image.jpg" alt="插图"></figure>
              <blockquote><p>重复引用内容</p></blockquote>
              <p>相同正文</p><p>相同正文</p>
            </div></div>
        """.trimIndent()

        val doc = NovelParser.parse(html)

        assertEquals(
            listOf("Image", "Quote", "Paragraph", "Paragraph"),
            doc.blocks.map { it::class.simpleName },
        )
        assertEquals(1, doc.blocks.filterIsInstance<NovelBlock.Image>().size)
        assertEquals(2, doc.blocks.filterIsInstance<NovelBlock.Paragraph>().count { it.text == "相同正文" })
        assertEquals("重复引用内容\n相同正文\n相同正文", doc.fullText)
    }

    @Test
    fun `复合节点保留额外图片且不跳过未提取的图片容器`() {
        val html = """
            <div class="novel-content"><div>
              <figure><img src="first.jpg"><img src="second.jpg"></figure>
              <div class="novel-image"><img src="third.jpg"></div>
              <div class="novel-paragraph">正文<img src="fourth.jpg"></div>
            </div></div>
        """.trimIndent()
        val doc = NovelParser.parse(html)
        assertEquals(
            listOf("first.jpg", "second.jpg", "third.jpg", "fourth.jpg"),
            doc.blocks.filterIsInstance<NovelBlock.Image>().map { it.url },
        )
        assertEquals("正文", doc.fullText)
    }

    @Test
    fun `无结构化内容时退化文本兜底`() {
        val html = "<html><body><div>第一段内容\n\n第二段内容</div></body></html>"
        val doc = NovelParser.parse(html)
        assertTrue(doc.blocks.isNotEmpty())
        assertTrue(doc.fullText.isNotBlank())
        assertTrue(doc.fullText.contains("第一段内容"))
    }

    @Test
    fun `空字符串返回空文档`() {
        val doc = NovelParser.parse("")
        assertTrue(doc.blocks.isEmpty())
        assertEquals(0, doc.textLength)
    }

    @Test
    fun `字符偏移映射到对应块`() {
        val doc = NovelParser.parse(structuredHtml)
        val second = doc.blocks[1] as NovelBlock.Paragraph
        val offset = second.startChar + 1
        assertEquals(second, doc.blocks.single { offset in it.startChar until it.endChar })
        assertEquals(second.text[1], doc.fullText[offset])
    }

    @Test
    fun `百分比换算在 0 到 100 之间`() {
        val doc = NovelParser.parse(structuredHtml)
        assertEquals(0, doc.percentageAt(0))
        assertEquals(100, doc.percentageAt(doc.textLength))
        assertTrue(doc.percentageAt(doc.textLength / 2) in 1..99)
    }

    @Test
    fun `div 结构段落也能被解析`() {
        val html = "<body><div class='novel-content'><div class='novel-paragraph'>甲段落</div><div class='novel-paragraph'>乙段落</div></div></body>"
        val doc = NovelParser.parse(html)
        assertTrue(doc.blocks.size >= 2)
        val texts = doc.blocks.filterIsInstance<NovelBlock.Paragraph>().map { it.text }
        assertTrue(texts.any { it.contains("甲段落") })
        assertTrue(texts.any { it.contains("乙段落") })
    }

    @Test
    fun `纯 div 无 p 结构走全文兜底`() {
        val html = "<html><body><div>第一段内容</div><div>第二段内容</div></body></html>"
        val doc = NovelParser.parse(html)
        assertTrue(doc.fullText.isNotBlank())
        assertTrue(doc.fullText.contains("第一段内容"))
        assertTrue(doc.fullText.contains("第二段内容"))
    }

    @Test
    fun `script 与 style 内容被排除`() {
        val html = "<html><body><div><script>var x = '隐藏脚本';</script><p>正文可见</p></div></body></html>"
        val doc = NovelParser.parse(html)
        assertTrue(doc.fullText.contains("正文可见"))
        assertFalse(doc.fullText.contains("隐藏脚本"))
    }

    @Test
    fun `React 页面内嵌 JSON 兜底提取正文`() {
        val html = "<html><body><div id='root'></div>" +
            "<script>window.__INITIAL_STATE__={\"novel\":{\"content\":\"这是第一段正文内容，描写了故事的开始。\\n这是第二段正文内容，故事逐渐展开。\\n这是第三段正文内容，留下了悬念。\"}}</script>" +
            "</body></html>"
        val doc = NovelParser.parse(html)
        assertTrue(doc.fullText.contains("这是第一段正文内容"))
        assertTrue(doc.fullText.contains("这是第二段正文内容"))
        assertTrue(doc.fullText.contains("这是第三段正文内容"))
    }

    @Test
    fun `正文中的插图标记被切分为图片块`() {
        val html = "<html><body><div id='root'></div>" +
            "<script>window.pixiv={\"novel\":{\"text\":\"开头一段。\\n[uploadedimage:01.png]\\n中间一段。\\n[pixivimage:123456]\\n结尾一段。\"}}</script>" +
            "</body></html>"
        val imageUrls = mapOf("uploadedimage:01.png" to "https://i.pximg.net/novel-upload-original/img/2025/01/01/00/00/00/01.png")
        val doc = NovelParser.parse(html, imageUrls)

        val types = doc.blocks.map { it::class.simpleName }
        assertEquals(
            listOf("Paragraph", "Image", "Paragraph", "Image", "Paragraph"),
            types,
        )

        val images = doc.blocks.filterIsInstance<NovelBlock.Image>()
        // uploadedimage 用传入映射解析为真实 URL
        assertEquals("https://i.pximg.net/novel-upload-original/img/2025/01/01/00/00/00/01.png", images[0].url)
        // pixivimage 无映射时保留标记协议串，由上层异步解析
        assertEquals("pixivimage:123456", images[1].url)

        // 文本块不含标记，且图片不占用全文区间
        assertFalse(doc.fullText.contains("[uploadedimage"))
        assertFalse(doc.fullText.contains("[pixivimage"))
        assertTrue(doc.fullText.contains("开头一段"))
        assertTrue(doc.fullText.contains("结尾一段"))
        assertEquals(0, images[0].startChar)
        assertEquals(0, images[0].endChar)
    }

    @Test
    fun `段落中间嵌入图片时文本前后均保留`() {
        val html = "<html><body><div id='root'></div>" +
            "<script>window.pixiv={\"novel\":{\"text\":\"前半部分文字[uploadedimage:02.png]后半部分文字\"}}</script>" +
            "</body></html>"
        val imageUrls = mapOf("uploadedimage:02.png" to "https://i.pximg.net/x/02.png")
        val doc = NovelParser.parse(html, imageUrls)

        val types = doc.blocks.map { it::class.simpleName }
        assertEquals(listOf("Paragraph", "Image", "Paragraph"), types)
        val first = doc.blocks[0] as NovelBlock.Paragraph
        assertTrue(first.text.contains("前半部分文字"))
        val last = doc.blocks[2] as NovelBlock.Paragraph
        assertTrue(last.text.contains("后半部分文字"))
        // 进度全文按顺序拼接且不含标记
        assertTrue(doc.fullText.contains("前半部分文字"))
        assertTrue(doc.fullText.contains("后半部分文字"))
    }

    @Test
    fun `EpubNovelParser 解析相对路径且 blockquote 内嵌套 p 不重复成段`() {
        val tmp = File.createTempFile("epub_parser_test_", ".epub")
        try {
            ZipOutputStream(tmp.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("META-INF/container.xml"))
                zip.write(
                    """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="EPUB/opf/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"""
                        .toByteArray(),
                )
                zip.closeEntry()

                zip.putNextEntry(ZipEntry("EPUB/opf/content.opf"))
                zip.write(
                    """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0"><manifest><item id="ch1" href="../text/chap1.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="ch1"/></spine></package>"""
                        .toByteArray(),
                )
                zip.closeEntry()

                zip.putNextEntry(ZipEntry("EPUB/text/chap1.xhtml"))
                zip.write(
                    """<html><body><blockquote><p>引用段落</p></blockquote><p>普通正文</p></body></html>"""
                        .toByteArray(),
                )
                zip.closeEntry()
            }

            val totalBytes = java.util.zip.ZipFile(tmp).use { file ->
                file.entries().asSequence().sumOf { it.size }
            }
            assertEquals(null, EpubNovelParser.parse(tmp, maxTextBytes = totalBytes - 1))
            val stopped = runCatching {
                EpubNovelParser.parse(tmp) { throw java.util.concurrent.CancellationException() }
            }.exceptionOrNull()
            assertTrue(stopped is java.util.concurrent.CancellationException)
            val doc = EpubNovelParser.parse(tmp, maxTextBytes = totalBytes)
            assertNotNull(doc)
            val blocks = doc!!.blocks
            assertEquals(2, blocks.size)
            assertEquals(NovelBlock.Quote("引用段落", 0, 4), blocks[0])
            assertEquals(NovelBlock.Paragraph("普通正文", 5, 9), blocks[1])
        } finally {
            tmp.delete()
        }
    }
}
