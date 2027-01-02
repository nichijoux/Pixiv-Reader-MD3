package com.pixiv.reader.core.novel.codec

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelDocumentCodecTest {

    @Test
    fun `encode 后 decode 可还原全部块类型`() {
        val document = NovelDocument(
            blocks = listOf(
                NovelBlock.Paragraph("第一段"),
                NovelBlock.Heading("标题", level = 3),
                NovelBlock.Quote("引用"),
                NovelBlock.Image("https://example.com/a.jpg", "图注"),
                NovelBlock.Separator(),
            ),
            fullText = "第一段\n标题\n引用",
            textLength = 9,
        )
        val restored = NovelDocumentCodec.decode(NovelDocumentCodec.encode(document))
        assertNotNull(restored)
        assertEquals(5, restored!!.blocks.size)
        assertEquals(listOf(0, 4, 7, 0, 0), restored.blocks.map { it.startChar })
        assertEquals(listOf(3, 6, 9, 0, 0), restored.blocks.map { it.endChar })
        assertEquals("第一段", (restored.blocks[0] as NovelBlock.Paragraph).text)
        assertEquals(3, (restored.blocks[1] as NovelBlock.Heading).level)
        assertEquals("引用", (restored.blocks[2] as NovelBlock.Quote).text)
        assertEquals("https://example.com/a.jpg", (restored.blocks[3] as NovelBlock.Image).url)
        assertEquals("图注", (restored.blocks[3] as NovelBlock.Image).caption)
        assertTrue((restored.blocks[4] as NovelBlock.Separator).symbol.isNotBlank())
        assertEquals(document.fullText, restored.fullText)
        assertEquals(document.textLength, restored.textLength)
    }

    @Test
    fun `decode 非法 JSON 返回 null`() {
        assertNull(NovelDocumentCodec.decode("not-json"))
    }

    @Test fun strictCheckpointsRejectTrailingPayloadAndInvalidImages() {
        val doc = NovelDocument(listOf(NovelBlock.Image("a.jpg")), "")
        val json = NovelDocumentCodec.encode(doc)
        assertEquals(doc, NovelDocumentCodec.decode(json, checkpoint = true))
        for (broken in listOf(
            json + "garbage",
            json + json,
            json.replace("a.jpg", "  "),
            json.replace("\"a.jpg\"", "false"),
            json.replace("\"a.jpg\"", "\"a.jpg\",\"url\":\"b.jpg\""),
            json.replace("\"a.jpg\"", "\"a.jpg\",\"caption\":{}"),
        )) assertNull(broken, NovelDocumentCodec.decode(broken, checkpoint = true))
    }

    @Test fun checkpointsAndOlderFilesAcceptReorderedFieldsAndUnknownMetadata() {
        val json = """{"blocks":[{"text":"书","level":5,"type":"h"},{"caption":"标题","url":"a","type":"i"}],
            "metadata":{"v":[true,4,null]},"fullText":"书","textLength":1}"""
        val doc = NovelDocument(listOf(NovelBlock.Heading("书", 5, 0, 1), NovelBlock.Image("a", "标题")), "书")
        assertEquals(doc, NovelDocumentCodec.decode(json, checkpoint = true))
        assertEquals(doc, NovelDocumentCodec.decode(json))
        val old = """{"blocks":[{"type":"p","text":3},{"type":"q"}],"fullText":"3\n"}"""
        assertEquals(listOf(NovelBlock.Paragraph("3", 0, 1), NovelBlock.Quote("", 2, 2)),
            requireNotNull(NovelDocumentCodec.decode(old)).blocks)
    }

    @Test fun legacyDocumentsKeepKnownBlocksWithoutCheckpointRequirements() {
        val raw = """{"fullText":"书","blocks":[{"type":"?"},{"type":"h","text":"书"},{"type":"i","url":"A"}]}"""
        val restored = requireNotNull(NovelDocumentCodec.decode(raw))
        assertEquals(listOf(NovelBlock.Heading("书", 2, 0, 1), NovelBlock.Image("A")), restored.blocks)
        assertEquals(1, restored.textLength)
    }

    @Test fun everyStringFieldSurvivesJsonEscapingAndLongUnicodeText() {
        val special = "\"\\</>&\u0000\b\u000C\r\n\t\u001F\u0085\u2028\u2029𠀀"
        val text = special + "𠀀".repeat(65_536)
        val document = NovelDocument(
            listOf(NovelBlock.Paragraph(text, 0, text.length), NovelBlock.Separator(special),
                NovelBlock.Image("https://example.invalid/a?$special", special)), text,
        )
        assertEquals(document, NovelDocumentCodec.decode(NovelDocumentCodec.encode(document)))
    }

    @Test
    fun `空文档编解码保持为空`() {
        val restored = NovelDocumentCodec.decode(NovelDocumentCodec.encode(NovelDocument.EMPTY))
        assertNotNull(restored)
        assertTrue(restored!!.blocks.isEmpty())
        assertEquals("", restored.fullText)
    }

    @Test
    fun `图片块 caption 缺失时还原为 null`() {
        val document = NovelDocument(
            blocks = listOf(NovelBlock.Image("https://x/i.jpg")),
            fullText = "",
        )
        val restored = NovelDocumentCodec.decode(NovelDocumentCodec.encode(document))
        assertNotNull(restored)
        val img = restored!!.blocks[0] as NovelBlock.Image
        assertNull(img.caption)
    }
}
