package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.novel.export.ExportBook
import com.pixiv.reader.core.novel.export.ExportChapter
import com.pixiv.reader.core.novel.export.loadImages
import com.pixiv.reader.core.novel.export.writeEntry
import com.pixiv.reader.core.novel.codec.NovelDocumentCodec
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.parser.EpubNovelParser
import com.pixiv.reader.core.novel.parser.MarkdownNovelParser
import com.pixiv.reader.shared.*
import com.pixiv.reader.testing.ExportSamples
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
import org.jcodec.api.awt.AWTFrameGrab
import org.jcodec.common.io.NIOUtils
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import com.pixiv.reader.testing.DownloadSamples
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.FilterOutputStream
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO

class FileFormatsTest {
    @Test fun malformedFrameNamesAndEmptyManifestsAreNotPublished() = runBlocking {
        for (names in DownloadSamples.invalidFrames) {
            val metadata = AnimationInfo("fixture", names.map { AnimationFrame(it, 30) })
            assertTrue(names.toString(), runCatching {
                AnimationArchive.decode(DownloadSamples.archive(names), metadata)
            }.isFailure)
        }
    }

    @Test fun sharedFramesArePlayedInMetadataOrderWithRepeats() = runBlocking {
        val info = AnimationInfo("fixture", DownloadSamples.frameTimes.map { (file, delay) -> AnimationFrame(file, delay) })
        val frames = AnimationArchive.decode(DownloadSamples.archive(), info)
        assertEquals(DownloadSamples.frameBytes, List(frames.count) { frames.bytes(it).single().toInt() })
        assertEquals(DownloadSamples.frameTimes.map { it.second }, List(frames.count, frames::duration))
    }

    @Test fun completeArchiveRequiresItsDirectoryAndOnlyDeclaredFrames() = runBlocking {
        val info = AnimationInfo("fixture", listOf(AnimationFrame("first.jpg", -1), AnimationFrame("second.jpg", 70_000)))
        val zip = DownloadSamples.archive()
        val sequence = AnimationArchive.decode(zip, info)
        assertEquals(listOf(10, 60_000), List(sequence.count, sequence::duration))
        for (bad in listOf(zip.copyOf(zip.size - 22), byteArrayOf(1),
            DownloadSamples.archive(listOf("first.jpg", "second.jpg", "extra.jpg")))) {
            assertTrue(runCatching { AnimationArchive.decode(bad, info) }.isFailure)
            val original = folder.newFile().apply { writeBytes(bad) }
            assertTrue(runCatching { AnimationArchive.validate(original.toPath(), info) {} }.isFailure)
            assertArrayEquals(bad, original.readBytes())
        }
        val valid = folder.newFile().apply { writeBytes(zip) }
        AnimationArchive.validate(valid.toPath(), info) {}
        assertArrayEquals(zip, valid.readBytes())
    }

    @get:Rule val folder = TemporaryFolder()

    private val media = object : MediaSource {
        override suspend fun read(url: String, maxBytes: Int): ByteArray = error("Unexpected network")
        override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) =
            error("Unexpected network")
    }

    @Test fun sharedSeriesPreservesTextAndMissingImageSlot() = runBlocking {
        with(ExportSamples) {
            val works = chapters.mapIndexed { index, (title, document) ->
                Work(index + 1L, Kind.NOVEL, title, Creator(1, author), caption = caption) to document
            }
            val images = object : MediaSource by media {
                override suspend fun read(url: String, maxBytes: Int): ByteArray =
                    if (url == imageUrl) png else throw java.io.IOException("missing")
            }
            suspend fun export(format: String): ByteArray {
                val file = folder.newFile("sample.$format")
                file.outputStream().use { writeChapters(works.first().first, works, series, format, it, images) }
                return file.readBytes()
            }
            assertText("海 & 空", export("txt").decodeToString(), export("md").decodeToString())
            assertDocx(export("docx"), "image2.png")
            assertEpub(export("epub"))
        }
    }

    @Test fun documentRoundTrip() = runBlocking {
        val work = Work(91, Kind.NOVEL, "小径", Creator(13, "Sora"))
        val document = MarkdownNovelParser.parse("# 第一章\n\n清晨的森林很安静。\n\nA quiet path.")
        val book = Book(work.title, work.creator.name, document)
        for (format in listOf("txt", "md", "epub", "docx", "pixiv", "pdf")) {
            val file = folder.newFile("test.$format")
            file.outputStream().use { writeBook(work, book, format, it, media) }
            val text = when (format) {
                "pdf" -> Loader.loadPDF(file).use { PDFTextStripper().getText(it) }
                "docx" -> ZipFile(file).use { archive ->
                    archive.getInputStream(archive.getEntry("word/document.xml")).bufferedReader().use { it.readText() }
                }
                "pixiv" -> requireNotNull(NovelDocumentCodec.decode(file.readText())).fullText
                "epub" -> requireNotNull(EpubNovelParser.parse(file)).fullText
                else -> file.readText()
            }
            assertTrue(format, text.contains("清晨的森林很安静"))
            assertTrue(format, text.contains("A quiet path."))
        }
    }

    @Test fun orderedChaptersRoundTripInEveryFormat() = runBlocking {
        val work = Work(55, Kind.NOVEL, "Series", Creator(3, "Studio"))
        val chapters = listOf(
            work.copy(id = 11, title = "One") to MarkdownNovelParser.parse("海边的灯塔"),
            work.copy(id = 12, title = "Two") to MarkdownNovelParser.parse("森林的早晨"),
        )
        for (format in listOf("txt", "md", "epub", "docx", "pixiv", "pdf")) {
            val file = folder.newFile("series.$format")
            file.outputStream().use { writeChapters(work, chapters, work.title, format, it, media) }
            val text = when (format) {
                "pdf" -> Loader.loadPDF(file).use { PDFTextStripper().getText(it) }
                "docx" -> ZipFile(file).use { archive ->
                    archive.getInputStream(archive.getEntry("word/document.xml")).bufferedReader().use { it.readText() }
                }
                "pixiv" -> {
                    val parsed = requireNotNull(NovelDocumentCodec.decode(file.readText()))
                    val title = parsed.blocks.filterIsInstance<com.pixiv.reader.core.novel.model.NovelBlock.Heading>().last()
                    assertEquals("Two", parsed.fullText.substring(title.startChar, title.endChar))
                    parsed.fullText
                }
                "epub" -> requireNotNull(EpubNovelParser.parse(file)).fullText
                else -> file.readText()
            }
            assertTrue(format, text.contains("海边的灯塔"))
            assertTrue(format, text.indexOf("森林的早晨") > text.indexOf("海边的灯塔"))
        }
    }

    @Test fun gifIllustrationKeepsItsBytesWhenExportedToDocx() = runBlocking {
        val url = "https://example.invalid/image.gif"
        val out = ByteArrayOutputStream()
        assertTrue(ImageIO.write(BufferedImage(7, 5, BufferedImage.TYPE_INT_RGB), "gif", out))
        val gif = out.toByteArray()
        val chapter = MarkdownNovelParser.parse("正文")
        val doc = chapter.copy(blocks = chapter.blocks + NovelBlock.Image(url))
        val source = object : MediaSource by media {
            override suspend fun read(url: String, maxBytes: Int) = gif
        }
        val book = Work(42, Kind.NOVEL, "海", Creator(1, "Sora"))
        val file = folder.newFile("figure.docx")
        file.outputStream().use { writeChapters(book, listOf(book to doc), null, "docx", it, source) }
        ZipFile(file).use { archive ->
            val entry = requireNotNull(archive.getEntry("word/media/image1.gif"))
            assertArrayEquals(gif, archive.getInputStream(entry).use { it.readBytes() })
        }
    }

    @Test fun duplicateImagesKeepSeparateEntriesAndStillConsumeTheOutputBudget() = runBlocking {
        val first = ExportSamples.imageUrl
        val last = "https://example.invalid/last.png"
        val png = ExportSamples.png
        val calls = mutableListOf<Pair<String, Int>>()
        val images = object : MediaSource by media {
            override suspend fun read(url: String, maxBytes: Int): ByteArray {
                calls += url to maxBytes
                return png.copyOf()
            }
        }
        val book = Work(42, Kind.NOVEL, "海", Creator(1, "Sora"))
        val doc = MarkdownNovelParser.parse("正文")
        val chapters = listOf(first, first, last).mapIndexed { index, url ->
            book.copy(id = index + 1L) to doc.copy(blocks = doc.blocks + NovelBlock.Image(url))
        }
        val file = folder.newFile("repeated.docx")
        file.outputStream().use { writeChapters(book, chapters, "海", "docx", it, images) }
        assertEquals(listOf(first, last), calls.map { it.first })
        val limited = ExportBook(42, "Sora", "", chapters.map { ExportChapter(it.first.title, it.second) }, "海")
        val limits = mutableListOf<Int>()
        val slots = limited.loadImages(false, 48_000_000L, "jpeg", true, 2L * png.size + 1) { _, remaining ->
            limits += remaining
            png
        }
        assertEquals(listOf(2 * png.size + 1, 1), limits)
        assertEquals(listOf("image1.png", "image2.png", null), slots.map { it?.ref })
        ZipFile(file).use { archive ->
            for (index in 1..3) {
                val entry = requireNotNull(archive.getEntry("word/media/image$index.png"))
                assertArrayEquals(png, archive.getInputStream(entry).use { it.readBytes() })
            }
            val rels = archive.getInputStream(archive.getEntry("word/_rels/document.xml.rels"))
                .bufferedReader().use { it.readText() }
            for (index in 1..3) assertTrue("media/image$index.png" in rels)
        }
    }

    @Test fun docxWritesIncrementallyAndKeepsImageSlotsAcrossChapters() = runBlocking {
        val work = Work(55, Kind.NOVEL, "A & B", Creator(3, "Studio"))
        val first = frame(0x0000ff)
        val last = frame(0x00ff00)
        val images = object : MediaSource by media {
            override suspend fun read(url: String, maxBytes: Int) = when (url) {
                "https://example.invalid/1.png" -> first
                "https://example.invalid/3.png" -> last
                else -> throw java.io.IOException("missing")
            }
        }
        val chapters = listOf("开头" to listOf(1, 2), "结尾" to listOf(3)).mapIndexed { index, (text, ids) ->
            val doc = MarkdownNovelParser.parse(text)
            val blocks = doc.blocks + ids.map { NovelBlock.Image("https://example.invalid/$it.png") }
            work.copy(id = index + 1L, title = "章 ${index + 1}") to doc.copy(blocks = blocks)
        }
        val file = folder.newFile("illustrated.docx")
        var largestWrite = 0
        val target = object : FilterOutputStream(file.outputStream()) {
            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                largestWrite = maxOf(largestWrite, length)
                out.write(bytes, offset, length)
            }
        }
        target.use { writeChapters(work, chapters, work.title, "docx", it, images) }
        ZipFile(file).use { book ->
            fun entry(path: String) = book.getInputStream(book.getEntry(path)).use { it.readBytes() }
            val xml = entry("word/document.xml").decodeToString()
            val rels = entry("word/_rels/document.xml.rels").decodeToString()
            assertTrue(xml.contains("A &amp; B"))
            val markers = listOf("开头", "r:embed=\"rId2\"", "结尾", "r:embed=\"rId3\"").map(xml::indexOf)
            assertTrue(markers.first() >= 0 && markers.zipWithNext().all { (a, b) -> a < b })
            assertFalse(xml.contains("rId4"))
            assertFalse(rels.contains("image2.png"))
            assertTrue(rels.contains("media/image1.png") && rels.contains("media/image3.png"))
            assertArrayEquals(first, entry("word/media/image1.png"))
            assertArrayEquals(last, entry("word/media/image3.png"))
            assertEquals(7, book.size())
        }
        assertTrue("DOCX 不应整包写回", largestWrite < file.length())
    }

    @Test fun memoryFailureDuringPdfLayoutLeavesNoOutputAndAllowsRetry() {
        val work = Work(55, Kind.NOVEL, "清晨", Creator(3, "Sora"))
        val book = ExportBook(work.id, work.creator.name, "", listOf(
            ExportChapter(work.title, MarkdownNovelParser.parse("### 序章\n雪与星")),
        ), null)
        val failure = OutOfMemoryError("test")
        val output = ByteArrayOutputStream()
        var checks = 0
        val result = runCatching {
            writePdf(work, book, emptyList(), output) {
                if (++checks == 3) throw failure
            }
        }
        assertSame(failure, result.exceptionOrNull())
        assertEquals(0, output.size())
        writePdf(work, book, emptyList(), output) {}
        Loader.loadPDF(output.toByteArray()).use { pdf ->
            val text = PDFTextStripper().getText(pdf).filterNot(Char::isWhitespace)
            assertEquals("清晨Sora序章雪与星", text)
        }
    }

    @Test fun pdfLongTitleAndTallImageRetainCjkTextAndReleaseOnFailure() = runBlocking {
        val title = "晨光与星空".repeat(50)
        val work = Work(55, Kind.NOVEL, title, Creator(3, "Sora"))
        val art = BufferedImage(100, 2400, BufferedImage.TYPE_INT_RGB)
        val png = ByteArrayOutputStream().apply { ImageIO.write(art, "png", this) }.toByteArray()
        val images = object : MediaSource by media {
            override suspend fun read(url: String, maxBytes: Int) = png
        }
        val text = MarkdownNovelParser.parse("长图之前")
        val document = text.copy(blocks = text.blocks + NovelBlock.Image("https://example.invalid/long.png") +
            NovelBlock.Paragraph("长图之后"))
        val book = Book(title, "Sora", document)
        val file = folder.newFile("long.pdf")
        file.outputStream().use { writeBook(work, book, "pdf", it, images) }
        Loader.loadPDF(file).use { pdf ->
            assertTrue(pdf.numberOfPages >= 3)
            val value = PDFTextStripper().getText(pdf).filterNot(Char::isWhitespace)
            assertTrue(value.contains(title))
            assertTrue(value.indexOf("长图之前") in 0 until value.indexOf("长图之后"))
            assertEquals(1, pdf.pages.sumOf { page -> page.resources.xObjectNames.count() })
        }
        val failed = object : java.io.OutputStream() {
            override fun write(b: Int) = throw java.io.IOException("full")
        }
        assertTrue(runCatching { writeBook(work, book, "pdf", failed, images) }.exceptionOrNull() is java.io.IOException)
        assertTrue(file.delete())
    }

    @Test fun restoringSeriesRefetchesOnlyPartsWithLostImageData() = runBlocking {
        val series = Work(8, Kind.NOVEL, "书", Creator(1, "作者"), seriesId = 8)
        val plan = listOf(Chapter(11, "甲", 1), Chapter(22, "乙", 2))
        val staging = DownloadStaging.create(folder.root.toPath(), 1)
        val reads = mutableListOf<Long>()
        val document = MarkdownNovelParser.parse("正文\n![图](data:image/jpeg;base64,AA==)")
        val books = object : BookSource {
            override suspend fun read(id: Long, source: String, conversion: Int): Book {
                reads += id
                return Book("章节", "作者", document)
            }
        }
        suspend fun restore() = readSeries(books, series, plan, staging, {}, {}).map { it.second }
        val expected = listOf(document, document)
        assertEquals(expected, restore())
        val part = staging.part("chapter-22.part").toFile()
        for (image in listOf(
            """{"type":"?","url":"x"}""", """{"url":"x"}""", """{"type":"i"}""",
            """{"type":"i","url":" "}""", """{"type":"i","url":"x","caption":{}}""",
        )) {
            reads.clear()
            part.writeText("""{"textLength":2,"fullText":"正文","blocks":[{"type":"p","text":"正文"},$image]}""")
            assertEquals(expected, restore())
            assertEquals(listOf(22L), reads)
            reads.clear()
            assertEquals(expected, restore())
            assertTrue(reads.isEmpty())
        }
    }

    @Test fun restoredSeriesMustMatchTheOrderedScopeAndDownloadKind() {
        val chapters = listOf(Chapter(22, "乙", 2), Chapter(11, "甲", 1))
        val row = Download(DownloadKey("series", 8, "txt", "chapters:11,22"),
            Work(8, Kind.NOVEL, "书", Creator(1, "A"), seriesId = 8), 1, "queued", 0f, chapters = chapters)
        assertEquals(chapters.reversed(), row.exportChapters())
        assertEquals(chapters.reversed(), row.copy(key = row.key.copy(scope = "")).exportChapters())
        for (bad in listOf("chapters:", "chapters:22,11", "chapters:11", "partial", "series")) {
            assertTrue(runCatching { row.copy(key = row.key.copy(scope = bad)).exportChapters() }.isFailure)
        }
        assertTrue(runCatching { row.copy(chapters = null).exportChapters() }.isFailure)
        assertTrue(runCatching { row.copy(chapters = chapters + chapters.first()).exportChapters() }.isFailure)
        assertTrue(runCatching { row.copy(key = DownloadKey("novel", 8, "txt")).exportChapters() }.isFailure)
    }

    private fun frame(rgb: Int): ByteArray {
        val image = BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB)
        image.setRGB(0, 0, 64, 48, IntArray(64 * 48) { rgb }, 0, 64)
        return ByteArrayOutputStream().use { ImageIO.write(image, "png", it); it.toByteArray() }
    }

    private fun archive(vararg entries: Pair<String, ByteArray>) = ByteArrayOutputStream().use { out ->
        ZipOutputStream(out).use { zip -> entries.forEach { zip.writeEntry(it.first, it.second) } }
        out.toByteArray()
    }

    @Test fun gifRetainsDesktopSizeTransparencyAndNearColorsAcrossPaletteChanges() = runBlocking {
        fun png(color: (Int, Int) -> Int): ByteArray {
            val image = BufferedImage(769, 32, BufferedImage.TYPE_INT_ARGB)
            for (y in 0 until image.height) for (x in 0 until image.width) image.setRGB(x, y, color(x, y))
            return ByteArrayOutputStream().use { ImageIO.write(image, "png", it); it.toByteArray() }
        }
        val near = png { x, _ -> if (x == 0) 0 else 0xff123450.toInt() + x % 2 }
        val many = png { x, y -> if (x == 0) 0 else 0xff000000.toInt() or ((x * 7951 + y * 131071) and 0xffffff) }
        val info = AnimationInfo("fixture", listOf(AnimationFrame("a.png", 40), AnimationFrame("b.png", 50)))
        val sequence = AnimationArchive.decode(archive("a.png" to near, "b.png" to many), info)
        val file = folder.newFile("palette.gif")
        sequence.writeGif(file.toPath())
        val reader = ImageIO.getImageReadersByFormatName("gif").next()
        try {
            ImageIO.createImageInputStream(file).use { input ->
                reader.input = input
                val first = reader.read(0)
                assertEquals(769, first.width)
                assertEquals(0, first.getRGB(0, 0) ushr 24)
                assertEquals(0xff123451.toInt(), first.getRGB(1, 0))
                assertEquals(0xff123450.toInt(), first.getRGB(2, 0))
                val last = reader.read(1)
                assertEquals(0, last.getRGB(0, 31) ushr 24)
                assertEquals(255, last.getRGB(768, 31) ushr 24)
            }
        } finally {
            reader.dispose()
        }
    }

    @Test fun gifLoopAndDelayUseTheCumulativeFrameTimeline() = runBlocking {
        val times = listOf(75, 15, 130)
        val info = AnimationInfo("fixture", times.mapIndexed { i, ms -> AnimationFrame("$i.png", ms) })
        val frames = AnimationArchive.decode(archive("0.png" to frame(0xff0000), "1.png" to frame(0x00ff00),
            "2.png" to frame(0x0000ff)), info)
        val gif = folder.newFile("timing.gif")
        frames.writeGif(gif.toPath())
        val reader = ImageIO.getImageReadersByFormatName("gif").next()
        try {
            ImageIO.createImageInputStream(gif).use { input ->
                reader.input = input
                assertEquals(3, reader.getNumImages(true))
                val delays = times.indices.map { index ->
                    val metadata = reader.getImageMetadata(index)
                    val root = metadata.getAsTree(metadata.nativeMetadataFormatName) as javax.imageio.metadata.IIOMetadataNode
                    val node = root.getElementsByTagName("GraphicControlExtension").item(0)
                    node.attributes.getNamedItem("delayTime").nodeValue.toInt()
                }
                assertEquals(listOf(8, 1, 13), delays)
                val first = reader.getImageMetadata(0)
                val root = first.getAsTree(first.nativeMetadataFormatName) as javax.imageio.metadata.IIOMetadataNode
                val loop = root.getElementsByTagName("ApplicationExtension").item(0) as javax.imageio.metadata.IIOMetadataNode
                assertEquals("NETSCAPE", loop.getAttribute("applicationID"))
                assertArrayEquals(byteArrayOf(1, 0, 0), loop.userObject as ByteArray)
            }
        } finally {
            reader.dispose()
        }
    }

    @Test fun mp4PreservesAllVariableLengthFramesIncludingTheLast() = runBlocking {
        val times = listOf(75, 15, 130)
        val info = AnimationInfo("fixture", times.mapIndexed { i, ms -> AnimationFrame("$i.png", ms) })
        val frames = AnimationArchive.decode(archive("0.png" to frame(0xff0000), "1.png" to frame(0x00ff00),
            "2.png" to frame(0x0000ff)), info)
        val mp4 = folder.newFile("timing.mp4")
        frames.writeMp4(mp4.toPath())
        NIOUtils.readableChannel(mp4).use { input ->
            val track = org.jcodec.containers.mp4.demuxer.MP4Demuxer.createMP4Demuxer(input).videoTrack
            val packets = generateSequence { track.nextFrame() }.toList()
            assertEquals(listOf(0L, 75L, 90L), packets.map { it.pts * 1000L / it.timescale })
            assertEquals(times.map(Int::toLong), packets.map { it.duration * 1000L / it.timescale })
        }
    }

    @Test fun originalFrameOrderAndEncoders() = runBlocking {
        val info = AnimationInfo("fixture", listOf(AnimationFrame("b.png", 90), AnimationFrame("a.png", 120)))
        val first = frame(0x0000ff)
        val second = frame(0x00ff00)
        val sequence = AnimationArchive.decode(archive("a.png" to second, "b.png" to first), info)
        assertArrayEquals(first, sequence.bytes(0))
        assertEquals(120, sequence.duration(1))
        val gif = folder.newFile("frames.gif")
        sequence.writeGif(gif.toPath())
        val reader = ImageIO.getImageReadersByFormatName("gif").next()
        try {
            ImageIO.createImageInputStream(gif).use { input ->
                reader.input = input
                assertEquals(2, reader.getNumImages(true))
                assertEquals(0x0000ff, reader.read(0).getRGB(0, 0) and 0xffffff)
            }
        } finally { reader.dispose() }
        val movie = folder.newFile("frames.mp4")
        sequence.writeMp4(movie.toPath())
        NIOUtils.readableChannel(movie).use { source ->
            val grab = AWTFrameGrab.createAWTFrameGrab(source)
            val sample = grab.frame
            assertEquals(64, sample.width)
            assertEquals(48, sample.height)
        }
        assertTrue(runCatching { AnimationArchive.decode(archive("../b.png" to first), info) }.isFailure)
        assertTrue(runCatching { AnimationArchive.decode(archive("a.png" to first), info) }.isFailure)
    }
}
