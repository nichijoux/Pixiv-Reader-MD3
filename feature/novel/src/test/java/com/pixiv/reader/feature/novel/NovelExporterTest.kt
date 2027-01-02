package com.pixiv.reader.feature.novel

import org.junit.Assert.assertSame
import com.pixiv.reader.core.novel.export.loadImages
import com.pixiv.reader.core.novel.parser.EpubNovelParser
import java.io.File
import com.pixiv.reader.core.novel.export.writeDocx
import kotlinx.coroutines.runBlocking
import com.pixiv.reader.core.novel.export.ExportImage
import com.pixiv.reader.core.novel.export.writeEntry
import com.pixiv.reader.core.novel.export.escapeXml
import com.pixiv.api.model.Novel
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.format.NovelFileNameTemplate
import com.pixiv.reader.core.common.format.renderNovelFileName
import com.pixiv.reader.core.common.format.sanitizeFileName
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.export.EpubImageRef
import com.pixiv.reader.feature.novel.data.exportBook
import com.pixiv.reader.core.novel.export.buildMarkdown
import com.pixiv.reader.core.novel.export.buildTocHierarchy
import com.pixiv.reader.core.novel.export.buildTxt
import com.pixiv.reader.core.novel.export.docxHeading
import com.pixiv.reader.core.novel.export.docxImage
import com.pixiv.reader.feature.novel.data.formatChapters
import com.pixiv.reader.core.novel.export.imageDimensions
import com.pixiv.reader.core.novel.export.mimeFromUrl
import com.pixiv.reader.core.novel.export.writeEpub
import com.pixiv.reader.testing.ExportSamples
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelExporterTest {

    @Test fun sharedSeriesPreservesTextAndMissingImageSlot() = with(ExportSamples) {
        val works = chapters.mapIndexed { index, (title, document) ->
            Novel(index + 1L, title, "<b>A &lt; B</b>", user = User(1, name = author)) to document
        }
        val image = ExportImage("image1.png", png, "image/png", 1, 1)
        val images = listOf(null, image)
        val book = works.exportBook(series)
        assertText("第一卷 潮", book.buildTxt(), book.buildMarkdown(images))
        assertDocx(buildDocx(works, series, images), "image1.png")
        val css = requireNotNull(NovelExporterTest::class.java.getResource("/epub/Main.css")).readText()
        assertEpub(buildEpub(works, series, listOf(image.copy(ref = "img_0_1.png")), css))
    }

    @Test fun repeatedValidImageSharesBytesAcrossChaptersButNotAcrossExports() = runBlocking {
        val book = ExportSamples.chapters.mapIndexed { index, (title, document) ->
            val images = List(if (index == 0) 2 else 1) { NovelBlock.Image(ExportSamples.imageUrl) }
            Novel(index + 1L, title) to document.copy(blocks = images)
        }.exportBook(ExportSamples.series)
        var reads = 0
        suspend fun load() = book.loadImages {
            if (++reads % 2 == 1) byteArrayOf(1, 2) else ExportSamples.png.copyOf()
        }
        val images = load()
        assertEquals(2, reads)
        assertEquals(listOf(null, "image1.png", "image2.png"), images.map { it?.ref })
        assertSame(images[1]!!.bytes, images[2]!!.bytes)
        val next = load()
        assertEquals(4, reads)
        assertTrue(images[1]!!.bytes !== next[1]!!.bytes)
    }

    @Test fun productionImageSequenceKeepsHolesAndEpubReadsBack() = runBlocking {
        with(ExportSamples) {
            val book = chapters.mapIndexed { index, (title, document) ->
                Novel(index + 1L, title, "<b>A &lt; B</b>", user = User(1, name = author)) to document
            }.exportBook(series)
            val images = book.loadImages { url -> if (url == imageUrl) png else null }
            assertEquals(listOf(null, "image1.png"), images.map { it?.ref })
            val bytes = ByteArrayOutputStream()
            book.writeDocx(bytes, images)
            assertDocx(bytes.toByteArray(), "image1.png")
            val file = File.createTempFile("export", ".epub")
            try {
                book.writeEpub(file.outputStream(), "") { zip ->
                    book.loadImages(epub = true) { url -> if (url == imageUrl) png else null }.filterNotNull().map {
                        zip.writeEntry("OEBPS/Images/${it.ref}", it.bytes)
                        EpubImageRef(it.ref, it.mime)
                    }
                }
                assertEpub(file.readBytes())
                val text = requireNotNull(EpubNovelParser.parse(file)).fullText
                assertTrue(text.indexOf("海辺 <夜>") in 0 until text.indexOf("雪 & 星"))
            } finally {
                file.delete()
            }
        }
    }

    private fun sampleNovel(id: Long = 123L, title: String = "测试小说"): Novel =
        Novel(id = id, title = title)

    private fun document(vararg blocks: NovelBlock): NovelDocument {
        val textLength = blocks.filterIsInstance<NovelBlock.Paragraph>().sumOf { it.text.length }
        return NovelDocument(blocks = blocks.toList(), fullText = "", textLength = textLength)
    }

    // ── 工具函数 ─────────────────────────────────────────────────────────────

    @Test
    fun `sanitizeFileName 替换文件系统非法字符`() {
        // 输入：a / b \ c : d ? . txt（`?` 也属非法字符，一并替换）
        assertEquals("a_b_c_d_.txt", sanitizeFileName("a/b\\c:d?.txt"))
        assertEquals("novel", sanitizeFileName(""))
        assertEquals("novel", sanitizeFileName("   "))
        assertFalse(sanitizeFileName("标题/系列").contains('/'))
    }

    @Test
    fun `renderNovelFileName 默认模板与系列回退`() {
        // 单本默认模板 {title}_{id}：非系列回退本作标题
        assertEquals(
            "测试小说_123",
            renderNovelFileName(NovelFileNameTemplate.DEFAULT_SINGLE, "测试小说", "作者", 123L, null),
        )
        // 单本模板：即使作品属于系列也用本作标题
        assertEquals(
            "测试小说_123",
            renderNovelFileName(NovelFileNameTemplate.DEFAULT_SINGLE, "测试小说", "作者", 123L, "示例系列"),
        )
    }

    @Test
    fun `renderNovelFileName 系列默认模板用系列标题`() {
        assertEquals(
            "示例系列_123",
            renderNovelFileName(NovelFileNameTemplate.DEFAULT_SERIES, "测试小说", "作者", 123L, "示例系列"),
        )
        // 系列模板但无系列信息 → {series} 直接为空（不回退），留下空段
        assertEquals(
            "_123",
            renderNovelFileName(NovelFileNameTemplate.DEFAULT_SERIES, "测试小说", "作者", 123L, null),
        )
    }

    @Test
    fun `renderNovelFileName 全部占位符替换`() {
        val template = "{title}@{author}_{id}_{series}"
        assertEquals(
            "测试小说@作者_123_示例系列",
            renderNovelFileName(template, "测试小说", "作者", 123L, "示例系列"),
        )
        // 作者缺失 → 空串
        assertEquals(
            "测试小说@_123_示例系列",
            renderNovelFileName(template, "测试小说", null, 123L, "示例系列"),
        )
    }

    @Test
    fun `renderNovelFileName 日期与收藏数占位符`() {
        val template = "{date}_{favcount}"
        // 日期取 ISO 前 10 位
        assertEquals(
            "2023-01-15_1200",
            renderNovelFileName(
                template,
                "测试小说", null, 123L, null,
                publishDate = "2023-01-15T12:00:00+09:00",
                favoriteCount = 1200,
            ),
        )
        // 缺失 → 空串
        assertEquals(
            "_",
            renderNovelFileName(template, "测试小说", null, 123L, null),
        )
    }

    @Test
    fun `renderNovelFileName 清洗非法字符与空白回退`() {
        // 标题含非法字符 → 清洗
        assertEquals(
            "测试_小说_123",
            renderNovelFileName(NovelFileNameTemplate.DEFAULT_SINGLE, "测试/小说", null, 123L, null),
        )
        // 模板不含占位符且为空白 → 回退默认
        assertEquals(
            "测试小说_123",
            renderNovelFileName("   ", "测试小说", null, 123L, null),
        )
    }

    @Test
    fun `escapeXml 转义特殊字符`() {
        assertEquals("&lt;a&gt;&amp;&quot;&apos;", escapeXml("<a>&\"'"))
    }

    // ── TXT ──────────────────────────────────────────────────────────────────

    @Test
    fun `buildTxt 输出标题作者并跳过插图`() {
        val txt = listOf(
            sampleNovel() to document(
                NovelBlock.Paragraph("第一段"),
                NovelBlock.Image("https://example.com/1.jpg"),
                NovelBlock.Quote("引用内容"),
            )
        ).exportBook(null).buildTxt()
        assertTrue(txt.contains("测试小说"))
        assertTrue(txt.contains("第一段"))
        assertTrue(txt.contains("> 引用内容"))
        assertFalse(txt.contains("example.com"))
    }

    // ── MARKDOWN ─────────────────────────────────────────────────────────────

    @Test
    fun `buildMarkdown 保留标题层级与引用并跳过插图`() {
        val md = listOf(
            sampleNovel() to document(
                NovelBlock.Paragraph("第一段"),
                NovelBlock.Image("https://example.com/1.jpg"),
                NovelBlock.Quote("引用内容"),
                NovelBlock.Heading("小节", 3),
                NovelBlock.Separator(),
            )
        ).exportBook(null).buildMarkdown()
        assertTrue(md.contains("# 测试小说"))
        assertTrue(md.contains("第一段"))
        assertTrue(md.contains("> 引用内容"))
        assertTrue(md.contains("### 小节"))
        assertTrue(md.contains("---"))
        assertFalse(md.contains("example.com"))
    }

    // ── DOCX ─────────────────────────────────────────────────────────────────

    @Test
    fun `buildDocx 生成最小 ooxml 容器与段落文本`() {
        val chapters = listOf(
            sampleNovel(1L, "第一章") to document(
                NovelBlock.Paragraph("内容一"),
                NovelBlock.Image("https://example.com/1.jpg"),
                NovelBlock.Quote("引用内容"),
            ),
        )
        val bytes = buildDocx(chapters, seriesTitle = "系列标题")

        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            val names = mutableListOf<String>()
            var docXml = ""
            var stylesXml = ""
            while (true) {
                val entry = zip.nextEntry ?: break
                names.add(entry.name)
                val content = zip.readBytes().toString(Charsets.UTF_8)
                if (entry.name == "word/document.xml") docXml = content
                if (entry.name == "word/styles.xml") stylesXml = content
            }
            assertEquals(
                listOf("[Content_Types].xml", "_rels/.rels", "word/document.xml", "word/_rels/document.xml.rels", "word/styles.xml"),
                names,
            )
            // 单本：书名 Title 样式（无独立章节标题）
            assertTrue(docXml.contains("""<w:pStyle w:val="Title"/>"""))
            assertTrue(docXml.contains("系列标题"))
            assertTrue(docXml.contains("内容一"))
            assertTrue(docXml.contains("引用内容"))
            // 插图不输出
            assertFalse(docXml.contains("example.com"))
            // 样式表含 Heading1/Heading2
            assertTrue(stylesXml.contains("Heading1"))
            assertTrue(stylesXml.contains("Heading2"))
        }
    }

    @Test
    fun `buildDocx 卷章节使用 Heading1 Heading2 层级`() {
        val chapters = listOf(
            sampleNovel(1L, "第一卷 相遇篇") to document(NovelBlock.Paragraph("卷内容")),
            sampleNovel(2L, "第一章 出发") to document(NovelBlock.Paragraph("章内容一")),
            sampleNovel(3L, "第二章 相遇") to document(NovelBlock.Paragraph("章内容二")),
            sampleNovel(4L, "番外 夏日") to document(NovelBlock.Paragraph("番外内容")),
        )
        val bytes = buildDocx(chapters, seriesTitle = "系列标题")
        var docXml = ""
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val content = zip.readBytes().toString(Charsets.UTF_8)
                if (entry.name == "word/document.xml") docXml = content
            }
        }
        // 书名 Title、卷 Heading1、卷下章节 Heading2（番外在卷后非卷 → 也归入卷下）
        assertTrue(docXml.contains("""<w:pStyle w:val="Title"/>"""))
        val h1Count = Regex("""<w:pStyle w:val="Heading1"/>""").findAll(docXml).count()
        val h2Count = Regex("""<w:pStyle w:val="Heading2"/>""").findAll(docXml).count()
        assertEquals(1, h1Count) // 第一卷
        assertEquals(3, h2Count) // 第一章 + 第二章 + 番外
        assertTrue(docXml.contains("第一卷 相遇篇"))
        assertTrue(docXml.contains("第一章 出发"))
        assertTrue(docXml.contains("番外 夏日"))
    }

    @Test
    fun `buildTocHierarchy 卷下含子章节且卷前章节为顶层`() {
        val chapters = listOf(
            sampleNovel(1L, "序章 开端") to document(),
            sampleNovel(2L, "第一卷 相遇篇") to document(),
            sampleNovel(3L, "第一章 出发") to document(),
            sampleNovel(4L, "第二章 相遇") to document(),
            sampleNovel(5L, "第二卷 离别篇") to document(),
            sampleNovel(6L, "第三章 告别") to document(),
        )
        val toc = chapters.exportBook(null).buildTocHierarchy()
        assertEquals(3, toc.size)
        // 序章：顶层
        assertEquals("序章 开端", toc[0].title)
        assertFalse(toc[0].isVolume)
        assertTrue(toc[0].children.isEmpty())
        // 第一卷：含第一/二章
        assertEquals("第一卷 相遇篇", toc[1].title)
        assertTrue(toc[1].isVolume)
        assertEquals(listOf(3 to "第一章 出发", 4 to "第二章 相遇"), toc[1].children)
        // 第二卷：含第三章
        assertEquals("第二卷 离别篇", toc[2].title)
        assertTrue(toc[2].isVolume)
        assertEquals(listOf(6 to "第三章 告别"), toc[2].children)
    }

    @Test
    fun `docxHeading 标题加粗带字号且转义特殊字符`() {
        assertTrue(docxHeading("A&B", 1).contains("<w:b/>"))
        assertTrue(docxHeading("A&B", 1).contains("A&amp;B"))
        assertTrue(docxHeading("标题", 2).contains("<w:sz w:val=\"32\"/>"))
    }

    // ── EPUB ─────────────────────────────────────────────────────────────────

    private fun buildDocx(
        chapters: List<Pair<Novel, NovelDocument>>,
        seriesTitle: String?,
        images: List<ExportImage?> = emptyList(),
    ): ByteArray {
        val bytes = ByteArrayOutputStream()
        chapters.exportBook(seriesTitle).writeDocx(bytes, images)
        return bytes.toByteArray()
    }

    private fun buildEpub(
        chapters: List<Pair<Novel, NovelDocument>>,
        seriesTitle: String?,
        images: List<ExportImage>,
        css: String,
    ): ByteArray = runBlocking {
        val bytes = ByteArrayOutputStream()
        chapters.exportBook(seriesTitle).writeEpub(bytes, css) { zip ->
            images.map { image ->
                zip.writeEntry("OEBPS/Images/${image.ref}", image.bytes)
                EpubImageRef(image.ref, image.mime)
            }
        }
        bytes.toByteArray()
    }

    private val sampleCss = """@font-face { font-family: "宋体"; }
p { text-indent: 2em; }"""

    @Test
    fun `buildEpub 生成标准 epub3 zip 结构`() {
        val chapters = listOf(
            sampleNovel(1L, "第一章 奈菲妮丝篇") to document(
                NovelBlock.Paragraph("内容一"),
                NovelBlock.Image("https://example.com/1.jpg"),
            ),
        )
        val bytes = buildEpub(
            chapters = chapters,
            seriesTitle = null,
            images = listOf(ExportImage("cover.jpg", byteArrayOf(1, 2, 3))),
            css = sampleCss,
        )

        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entries = 0
            var first = ""
            val names = mutableListOf<String>()
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entries == 0) first = entry.name
                names.add(entry.name)
                zip.readBytes()
                entries++
            }
            assertEquals("mimetype", first)
            assertTrue(names.contains("META-INF/container.xml"))
            assertTrue(names.contains("OEBPS/content.opf"))
            assertTrue(names.contains("OEBPS/nav.xhtml"))
            assertTrue(names.contains("OEBPS/toc.ncx"))
            assertTrue(names.contains("OEBPS/Styles/Main.css"))
            assertTrue(names.contains("OEBPS/Text/Section0.xhtml"))
            assertTrue(names.contains("OEBPS/Text/Section1.xhtml"))
            assertTrue(names.contains("OEBPS/Images/cover.jpg"))
            // 条目：mimetype + container + opf + nav + ncx + css + Section0 + Section1 + cover
            assertEquals(9, entries)
        }
    }

    @Test
    fun `buildEpub 章节内嵌图片引用成功下载的图片`() {
        val chapters = listOf(
            sampleNovel(1L, "第一章") to document(
                NovelBlock.Paragraph("正文"),
                NovelBlock.Image("https://example.com/1.jpg"),
                NovelBlock.Image("https://example.com/2.jpg"),
            ),
        )
        // 只有第 0 章第 1 张图下载成功（img_0_0.jpg 缺失）
        val bytes = buildEpub(
            chapters = chapters,
            seriesTitle = null,
            images = listOf(ExportImage("img_0_1.jpg", byteArrayOf(9))),
            css = sampleCss,
        )
        val xhtml = readChapter(bytes, 1)
        assertTrue(xhtml.contains("""src="../Images/img_0_1.jpg""""))
        assertFalse(xhtml.contains("img_0_0.jpg"))
    }

    @Test
    fun `EPUB 按章节和插图序号匹配且同序号优先采用第一张`() {
        val chapters = (1L..2L).map { id ->
            sampleNovel(id, "章节$id") to document(NovelBlock.Image("image"))
        }
        val images = listOf("img_1_0.png", "img_0_0.jpg", "img_0_0.webp").map {
            ExportImage(it, byteArrayOf(1))
        }
        val bytes = buildEpub(chapters, null, images, sampleCss)
        val first = readChapter(bytes, 1)
        assertTrue(first.contains("img_0_0.jpg"))
        assertFalse(first.contains("img_0_0.webp"))
        assertTrue(readChapter(bytes, 2).contains("img_1_0.png"))
    }

    @Test
    fun `buildEpub 章标题拆第N章徽标与章题并引用样式`() {
        val chapters = listOf(
            sampleNovel(1L, "第一章 奈菲妮丝篇") to document(NovelBlock.Paragraph("内容")),
        )
        val bytes = buildEpub(chapters, null, emptyList(), sampleCss)
        val xhtml = readChapter(bytes, 1)
        assertTrue(xhtml.contains("""<span class="Title-num">第一章</span><br/>"""))
        assertTrue(xhtml.contains("""<span class="Title-text">奈菲妮丝篇</span>"""))
        assertTrue(xhtml.contains("""<link href="../Styles/Main.css""""))
    }

    @Test
    fun `buildEpub 章标题前缀支持序章番外与第N卷`() {
        val chapters = listOf(
            sampleNovel(1L, "序章 起始之地") to document(NovelBlock.Paragraph("内容一")),
            sampleNovel(2L, "番外 夏日祭") to document(NovelBlock.Paragraph("内容二")),
            sampleNovel(3L, "第2卷 新篇") to document(NovelBlock.Paragraph("内容三")),
        )
        val bytes = buildEpub(chapters, null, emptyList(), sampleCss)
        val x1 = readChapter(bytes, 1)
        val x2 = readChapter(bytes, 2)
        val x3 = readChapter(bytes, 3)
        assertTrue(x1.contains("""<span class="Title-num">序章</span><br/>"""))
        assertTrue(x1.contains("""<span class="Title-text">起始之地</span>"""))
        assertTrue(x2.contains("""<span class="Title-num">番外</span><br/>"""))
        assertTrue(x2.contains("""<span class="Title-text">夏日祭</span>"""))
        assertTrue(x3.contains("""<span class="Title-num">第2卷</span><br/>"""))
        assertTrue(x3.contains("""<span class="Title-text">新篇</span>"""))
    }

    @Test
    fun `buildEpub 书名页与样式文件存在`() {
        val chapters = listOf(
            sampleNovel(1L, "测试小说") to document(NovelBlock.Paragraph("内容")),
        )
        val bytes = buildEpub(chapters, "系列标题", emptyList(), sampleCss)
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var section0 = ""
            var css = ""
            while (true) {
                val entry = zip.nextEntry ?: break
                val content = zip.readBytes().toString(Charsets.UTF_8)
                when (entry.name) {
                    "OEBPS/Text/Section0.xhtml" -> section0 = content
                    "OEBPS/Styles/Main.css" -> css = content
                }
            }
            assertTrue(section0.contains("<h1>系列标题</h1>"))
            assertTrue(css.contains(sampleCss))
        }
    }

    @Test
    fun `buildEpub 段落去全角缩进与分隔符渲染为破折号段落`() {
        val chapters = listOf(
            sampleNovel(1L, "第一章 奈菲妮丝篇") to document(
                NovelBlock.Paragraph("\u3000\u3000首段内容"),
                NovelBlock.Separator("——————"),
            ),
        )
        val bytes = buildEpub(chapters, null, emptyList(), sampleCss)
        val xhtml = readChapter(bytes, 1)
        assertTrue(xhtml.contains("<p>首段内容</p>"))
        assertFalse(xhtml.contains("\u3000\u3000"))
        assertTrue(xhtml.contains("<p>——————</p>"))
        assertFalse(xhtml.contains("<hr/>"))
    }

    @Test
    fun `buildEpub 卷章目录嵌套`() {
        val chapters = listOf(
            sampleNovel(1L, "第一卷 相遇篇") to document(NovelBlock.Paragraph("卷内容")),
            sampleNovel(2L, "第一章 出发") to document(NovelBlock.Paragraph("内容一")),
            sampleNovel(3L, "第二章 相遇") to document(NovelBlock.Paragraph("内容二")),
            sampleNovel(4L, "番外 夏日") to document(NovelBlock.Paragraph("内容三")),
        )
        val bytes = buildEpub(chapters, "系列标题", emptyList(), sampleCss)
        var nav = ""
        var ncx = ""
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val content = zip.readBytes().toString(Charsets.UTF_8)
                when (entry.name) {
                    "OEBPS/nav.xhtml" -> nav = content
                    "OEBPS/toc.ncx" -> ncx = content
                }
            }
        }
        // nav：卷为外层 li，卷下章节（含卷后的番外）在嵌套 ol 内
        assertTrue(nav.contains("""<li><a href="Text/Section1.xhtml">第一卷 相遇篇</a>"""))
        assertTrue(nav.contains("""<li><a href="Text/Section2.xhtml">第一章 出发</a></li>"""))
        assertTrue(nav.contains("""<li><a href="Text/Section3.xhtml">第二章 相遇</a></li>"""))
        assertTrue(nav.contains("""<li><a href="Text/Section4.xhtml">番外 夏日</a></li>"""))
        // 卷与子章节顺序：卷在前，子章节紧随其后，顶层章节最后
        val volIdx = ncx.indexOf("第一卷 相遇篇")
        val ch1Idx = ncx.indexOf("第一章 出发")
        val ch2Idx = ncx.indexOf("第二章 相遇")
        val fanIdx = ncx.indexOf("番外 夏日")
        assertTrue(volIdx != -1 && ch1Idx != -1 && ch2Idx != -1 && fanIdx != -1)
        assertTrue(ch1Idx > volIdx && ch2Idx > ch1Idx && fanIdx > ch2Idx)
        assertTrue(ncx.contains("""<content src="Text/Section1.xhtml"/>"""))
        assertTrue(ncx.contains("""<content src="Text/Section2.xhtml"/>"""))
    }

    // ── formatChapters（导出前格式化，对齐 format_novel） ──────────────────────

    @Test
    fun `formatChapters 合并硬换行段落`() {
        val chapters = listOf(
            sampleNovel(1L, "第一章") to document(
                NovelBlock.Paragraph("这是第一行"),
                NovelBlock.Paragraph("这是第二行。"),
                NovelBlock.Paragraph("独立段落。"),
            ),
        )
        val blocks = formatChapters(chapters)[0].second.blocks
        // 前两行合并为一段（末字符 。），第三行独立
        assertEquals(2, blocks.size)
        val first = blocks[0] as NovelBlock.Paragraph
        assertTrue(first.text.contains("这是第一行这是第二行。"))
        assertTrue(first.text.startsWith("\u3000\u3000"))
        assertEquals("独立段落。", (blocks[1] as NovelBlock.Paragraph).text.removePrefix("\u3000\u3000"))
    }

    @Test
    fun formattingLargeChaptersChecksCancellationDuringMerge() {
        val paragraphs = List(1_000) { NovelBlock.Paragraph("文字") }
        val cancelled = kotlinx.coroutines.CancellationException("cancel")
        var checks = 0
        val error = runCatching {
            formatChapters(listOf(sampleNovel() to NovelDocument(paragraphs, ""))) {
                if (++checks == 3) throw cancelled
            }
        }.exceptionOrNull()
        assertSame(cancelled, error)
        assertEquals(3, checks)
    }

    @Test
    fun fullWidthExclamationEndsAHardWrappedParagraph() {
        val text = "前文".repeat(512)
        val blocks = List(512) { NovelBlock.Paragraph("前文") } + listOf(
            NovelBlock.Paragraph("！"),
            NovelBlock.Paragraph("　　下一段。"),
            NovelBlock.Heading("第五卷 远方", 3),
            NovelBlock.Paragraph("第六章 归途"),
            NovelBlock.Image("cover"),
            NovelBlock.Quote("尾声"),
        )
        val raw = NovelDocument(blocks, "")
        val formatted = formatChapters(listOf(sampleNovel() to raw)).single().second
        assertEquals("　　$text！\n　　下一段。\n第1卷 远方\n第1章 归途\n尾声", formatted.fullText)
        assertEquals(3, (formatted.blocks[2] as NovelBlock.Heading).level)
        assertEquals(2, (formatted.blocks[3] as NovelBlock.Heading).level)
        assertEquals(NovelBlock.Image("cover"), formatted.blocks[4])
        assertEquals(formatted.textLength - 2, formatted.blocks.last().startChar)
        assertEquals(formatted.textLength, formatted.blocks.last().endChar)
    }

    @Test
    fun `formatChapters 卷章连续重排`() {
        val chapters = listOf(
            sampleNovel(1L, "第一章") to document(
                NovelBlock.Paragraph("第一卷 相遇篇"),
                NovelBlock.Paragraph("第一章 出发"),
                NovelBlock.Paragraph("第二章 相遇"),
                NovelBlock.Paragraph("序章 开端"),
            ),
            sampleNovel(2L, "第二章") to document(
                NovelBlock.Paragraph("第三章 告别"),
            ),
        )
        val formatted = formatChapters(chapters)
        val headings1 = formatted[0].second.blocks.filterIsInstance<NovelBlock.Heading>().map { it.text }
        val headings2 = formatted[1].second.blocks.filterIsInstance<NovelBlock.Heading>().map { it.text }
        // 照搬重排：忽略原标题编号，序章并入章节序号；章号跨章节连续
        assertEquals(listOf("第1卷 相遇篇", "第1章 出发", "第2章 相遇", "第3章 开端"), headings1)
        assertEquals(listOf("第4章 告别"), headings2)
    }

    @Test
    fun `formatChapters 标点规范化与词替换`() {
        val chapters = listOf(
            sampleNovel(1L, "第一章") to document(
                NovelBlock.Paragraph("hello, world: test!!"),
                NovelBlock.Paragraph("前穴被入侵了.."),
                NovelBlock.Paragraph("屁穴和后穴都要。"),
            ),
        )
        val texts = formatChapters(chapters)[0].second.blocks
            .filterIsInstance<NovelBlock.Paragraph>()
            .map { it.text.removePrefix("\u3000\u3000") }
        assertTrue(texts[0].contains("hello， world： test！！"))
        assertTrue(texts[1].contains("蜜穴被入侵了……"))
        assertTrue(texts[2].contains("菊穴和菊穴都要。"))
    }

    @Test
    fun `formatChapters 导出时统一转换标题引用和正文并保留原稿`() {
        val chapters = listOf(
            sampleNovel(1L, "第一章") to document(
                NovelBlock.Heading("關於閱讀"),
                NovelBlock.Quote("頭髮與發展"),
                NovelBlock.Paragraph("繁體中文測試。"),
            ),
        )
        val converted = formatChapters(chapters).single().second
        assertEquals("关于阅读\n头发与发展\n　　繁体中文测试。", converted.fullText)
        assertEquals("繁體中文測試。", (chapters.single().second.blocks.last() as NovelBlock.Paragraph).text)
    }

    @Test
    fun `formatChapters 保留图片分隔线与引用`() {
        val chapters = listOf(
            sampleNovel(1L, "第一章") to document(
                NovelBlock.Paragraph("第一段。"),
                NovelBlock.Image("https://example.com/1.jpg"),
                NovelBlock.Separator("——————"),
                NovelBlock.Quote("quote, ok!"),
                NovelBlock.Paragraph("第二段。"),
            ),
        )
        val blocks = formatChapters(chapters)[0].second.blocks
        assertTrue(blocks.any { it is NovelBlock.Image })
        assertTrue(blocks.any { it is NovelBlock.Separator })
        val quote = blocks.filterIsInstance<NovelBlock.Quote>().single()
        assertTrue(quote.text.contains("quote， ok！"))
    }

    // ── 内嵌图片（PDF/DOCX） ────────────────────────────────────────────────

    @Test
    fun `imageDimensions 解析 PNG 头宽高`() {
        // 最小 PNG：签名 8 字节 + IHDR（宽高 @16..23 = 100×50）
        val png = ByteArray(24).apply {
            set(0, 0x89.toByte()); set(1, 'P'.code.toByte()); set(2, 'N'.code.toByte()); set(3, 'G'.code.toByte())
            set(16, 0); set(17, 0); set(18, 0); set(19, 100)
            set(20, 0); set(21, 0); set(22, 0); set(23, 50)
        }
        assertEquals(100 to 50, imageDimensions(png))
    }

    @Test
    fun `imageDimensions 解析 WebP VP8 VP8L VP8X 宽高`() {
        val vp8 = ByteArray(30).apply {
            "RIFF".toByteArray().copyInto(this, 0)
            "WEBP".toByteArray().copyInto(this, 8)
            "VP8 ".toByteArray().copyInto(this, 12)
            this[23] = 0x9D.toByte(); this[24] = 0x01; this[25] = 0x2A
            this[26] = (320 and 0xFF).toByte(); this[27] = ((320 ushr 8) and 0x3F).toByte()
            this[28] = (240 and 0xFF).toByte(); this[29] = ((240 ushr 8) and 0x3F).toByte()
        }
        assertEquals(320 to 240, imageDimensions(vp8))

        val bits = (640 - 1) or ((480 - 1) shl 14)
        val vp8l = ByteArray(30).apply {
            "RIFF".toByteArray().copyInto(this, 0)
            "WEBP".toByteArray().copyInto(this, 8)
            "VP8L".toByteArray().copyInto(this, 12)
            this[20] = 0x2F
            this[21] = (bits and 0xFF).toByte()
            this[22] = ((bits ushr 8) and 0xFF).toByte()
            this[23] = ((bits ushr 16) and 0xFF).toByte()
            this[24] = ((bits ushr 24) and 0xFF).toByte()
        }
        assertEquals(640 to 480, imageDimensions(vp8l))

        val vp8x = ByteArray(30).apply {
            "RIFF".toByteArray().copyInto(this, 0)
            "WEBP".toByteArray().copyInto(this, 8)
            "VP8X".toByteArray().copyInto(this, 12)
            val wm1 = 1024 - 1
            val hm1 = 768 - 1
            this[24] = (wm1 and 0xFF).toByte()
            this[25] = ((wm1 ushr 8) and 0xFF).toByte()
            this[26] = ((wm1 ushr 16) and 0xFF).toByte()
            this[27] = (hm1 and 0xFF).toByte()
            this[28] = ((hm1 ushr 8) and 0xFF).toByte()
            this[29] = ((hm1 ushr 16) and 0xFF).toByte()
        }
        assertEquals(1024 to 768, imageDimensions(vp8x))
    }

    @Test
    fun `buildEpub 支持非 JPG 封面与章节 WebP 插图匹配`() {
        val chapters = listOf(
            sampleNovel(1L, "第一章") to document(
                NovelBlock.Paragraph("正文"),
                NovelBlock.Image("https://example.com/1.webp"),
            ),
        )
        val bytes = buildEpub(
            chapters = chapters,
            seriesTitle = null,
            images = listOf(
                ExportImage("cover.png", byteArrayOf(1), "image/png"),
                ExportImage("img_0_0.webp", byteArrayOf(2), "image/webp"),
            ),
            css = sampleCss,
        )
        var opf = ""
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val content = zip.readBytes().toString(Charsets.UTF_8)
                if (entry.name == "OEBPS/content.opf") opf = content
            }
        }
        val xhtml = readChapter(bytes, 1)
        assertTrue(opf.contains("""href="Images/cover.png" media-type="image/png" properties="cover-image""""))
        assertTrue(xhtml.contains("""src="../Images/img_0_0.webp""""))
    }

    @Test
    fun `imageDimensions 解析 JPEG SOF 宽高`() {
        // SOI + SOF0（length=17：高 60 宽 120，3 分量）
        val jpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xC0.toByte(), 0x00, 0x11,
            0x08, 0x00, 0x3C, 0x00, 0x78, 0x03,
            0x01, 0x22, 0x00, 0x02, 0x11, 0x00, 0x03, 0x11, 0x00,
        )
        assertEquals(120 to 60, imageDimensions(jpeg))
    }

    @Test
    fun `imageDimensions 无法识别返回 null`() {
        assertEquals(null, imageDimensions(ByteArray(4) { 0 }))
    }

    @Test
    fun `mimeFromUrl 按扩展名推断`() {
        assertEquals("image/jpeg", mimeFromUrl("https://i.pximg.net/img-master/img/1/2/a.jpg"))
        assertEquals("image/png", mimeFromUrl("https://example.com/a.PNG?x=1"))
        assertEquals("image/webp", mimeFromUrl("https://example.com/a.webp"))
        assertEquals("image/jpeg", mimeFromUrl("https://example.com/noext"))
    }

    @Test
    fun `docxImage 生成 drawing 与缩放`() {
        val maxCx = 9026L * 635L
        // 1000×500px → 像素×9525 EMU 后超可用宽 → 缩放到可用宽，cy 等比例
        val img = ExportImage("image1.jpg", ByteArray(4), "image/jpeg", 1000, 500)
        val xml = docxImage(img, "rId2")
        assertTrue(xml.contains("""r:embed="rId2""""))
        assertTrue(xml.contains("""<wp:extent cx="$maxCx" cy="${maxCx / 2}""""))
        // 小图（20×10px）不缩放：cx = 20×9525
        val small = ExportImage("image2.jpg", ByteArray(4), "image/jpeg", 20, 10)
        val xmlSmall = docxImage(small, "rId3")
        assertTrue(xmlSmall.contains("""<wp:extent cx="${20L * 9525L}" cy="${10L * 9525L}""""))
    }

    @Test
    fun `buildDocx 内嵌插图写入 media 与关系`() {
        val chapters = listOf(
            sampleNovel(1L) to document(
                NovelBlock.Paragraph("第一段。"),
                NovelBlock.Image("https://example.com/1.jpg"),
            ),
        )
        val img = ExportImage("image1.jpg", byteArrayOf(0xFF.toByte(), 0xD8.toByte()), "image/jpeg", 100, 50)
        val bytes = buildDocx(chapters, seriesTitle = null, images = listOf(img))
        var docXml = ""
        var docRels = ""
        var contentTypes = ""
        var hasMedia = false
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val content = zip.readBytes().toString(Charsets.UTF_8)
                when (entry.name) {
                    "word/document.xml" -> docXml = content
                    "word/_rels/document.xml.rels" -> docRels = content
                    "[Content_Types].xml" -> contentTypes = content
                    "word/media/image1.jpg" -> hasMedia = true
                }
            }
        }
        assertTrue(hasMedia)
        assertTrue(docXml.contains("""r:embed="rId2""""))
        assertTrue(docXml.contains("wp:extent"))
        assertTrue("图片关系应在文档级 rels", docRels.contains("""Target="media/image1.jpg""""))
        assertTrue(contentTypes.contains("""Extension="jpg""""))
    }

    @Test
    fun `buildMarkdown 插图以 data URI 内嵌`() {
        val chapters = listOf(
            sampleNovel(1L) to document(
                NovelBlock.Paragraph("第一段。"),
                NovelBlock.Image("https://example.com/1.jpg"),
                NovelBlock.Paragraph("第二段。"),
            ),
        )
        val img = ExportImage("image1.jpg", byteArrayOf(0xFF.toByte(), 0xD8.toByte()), "image/jpeg", 10, 5)
        val md = chapters.exportBook(null).buildMarkdown(listOf(img))
        assertTrue("md 应含 data URI 图片", md.contains("""![插图](data:image/jpeg;base64,/9g=)"""))
        // 无图片时不输出 data URI
        assertFalse(chapters.exportBook(null).buildMarkdown().contains("data:"))
    }

    /** 读取指定章节 xhtml。 */
    private fun readChapter(bytes: ByteArray, section: Int): String {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val content = zip.readBytes().toString(Charsets.UTF_8)
                if (entry.name == "OEBPS/Text/Section$section.xhtml") return content
            }
        }
        return ""
    }
}

