package com.pixiv.reader.feature.reader.data

import com.pixiv.reader.core.network.translate.TranslationProvider
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.parser.TxtNovelParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderTranslationTest {
    @Test
    fun textBlocksKeepTheirOriginalCoordinatesAndNoMediaIsSent() {
        val doc = NovelDocument(
            listOf(
                NovelBlock.Heading("篇名", 1, 0, 2),
                NovelBlock.Image("https://example.invalid/cover", "图注"),
                NovelBlock.Paragraph("　　正文😎", 3, 9),
                NovelBlock.Paragraph(" ", 10, 11),
                NovelBlock.Separator(),
                NovelBlock.Quote("引文", 12, 14),
            ),
            "篇名\n　　正文😎\n \n引文",
        )
        val parts = readerTranslationSegments(doc)
        val expected = listOf(0, 2, 5).map { doc.blocks[it] }
        assertEquals(expected.map { it.startChar }, parts.map { it.endChar - it.text.length })
        assertEquals(expected.map { it.endChar }, parts.map { it.endChar })
        assertEquals(expected.map { doc.fullText.substring(it.startChar, it.endChar) }, parts.map { it.text })
        assertTrue(readerTranslationSegments(NovelDocument.EMPTY).isEmpty())
    }

    @Test
    fun longSourceKeepsOneBlockAndUniqueRangesWithoutSplittingSurrogatePairs() {
        val source = "文".repeat(1_999) + "🦊" + "夜".repeat(5_003)
        val doc = TxtNovelParser.parse(source)
        assertEquals(1, doc.blocks.size)
        val parts = readerTranslationSegments(doc)
        assertEquals(1_999, parts.first().endChar)
        assertTrue(parts.size > 3)
        assertTrue(parts.all { it.text.length <= 2_000 })
        assertTrue(parts.zipWithNext().all { (a, b) -> a.endChar + b.text.length == b.endChar })
        assertEquals(source, parts.joinToString("") { it.text })
        assertEquals(source.length, parts.last().endChar)
    }

    @Test
    fun segmentPrefersSentenceBoundaryAndRetainsOriginalIndent() {
        val first = "　　" + "長".repeat(1_400) + "。"
        val second = "次".repeat(850)
        assertEquals(listOf(first, second), readerTranslationSegments(TxtNovelParser.parse(first + second)).map { it.text })
    }

    @Test
    fun longInputIsNotTruncatedOnAnyProviderAndWhitespaceIsPreserved() = runTest {
        val source = "　　" + "長い段落です。".repeat(750) + "\n\n" + "A".repeat(999) + "☕　"
        for (provider in TranslationProvider.entries) {
            val requests = mutableListOf<String>()
            val result = translateReaderChunks(source, provider) { requests.add(it); it }
            assertEquals(source, result)
            assertTrue(requests.size >= 3)
            assertTrue(requests.all { it.isNotBlank() && it.length <= 2_000 })
            if (provider == TranslationProvider.MYMEMORY) {
                assertTrue(requests.all { it.length <= 420 && it.toByteArray().size <= 500 })
            }
        }
    }

    @Test
    fun myMemoryUsesByteBoundaryForCjkAndEmojiAndBothLimitsForAscii() = runTest {
        for (sample in listOf("文".repeat(166) + "ab", "😃".repeat(125), "A".repeat(420), "日".repeat(166))) {
            val requests = mutableListOf<String>()
            val source = sample + "🦊end"
            val result = translateReaderChunks(source, TranslationProvider.MYMEMORY) { requests.add(it); it }
            assertEquals(listOf(sample, "🦊end"), requests)
            assertEquals(source, result)
            assertTrue(requests.all { it.toByteArray().size <= 500 && it.length <= 420 })
        }
    }

    @Test
    fun blankSourceNeverCreatesARequestAndBlankTranslationFails() = runTest {
        val space = "\n　　\t"
        assertEquals(space, translateReaderChunks(space, TranslationProvider.GOOGLE) { error("unexpected") })
        assertTrue(runCatching { translateReaderChunks("text", TranslationProvider.GOOGLE) { "  " } }.isFailure)
    }

    @Test
    fun failedPartDoesNotPublishAPartialTranslationOrEchoProviderDetailsAndCanRetry() = runTest {
        val source = "x".repeat(5_500)
        var calls = 0
        val error = runCatching {
            translateReaderChunks(source, TranslationProvider.CUSTOM_LLM) { part ->
                if (++calls == 2) error("provider echoed sensitive query")
                part
            }
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertFalse(error.toString().contains("sensitive"))
        assertNull(error?.cause)
        assertEquals(2, calls)
        assertEquals(source, translateReaderChunks(source, TranslationProvider.CUSTOM_LLM) { it })
    }

    @Test
    fun cancellationStopsSubsequentChunksAndIsNotReportedAsFailure() = runTest {
        var calls = 0
        val entered = CompletableDeferred<Unit>()
        val task = launch {
            translateReaderChunks("a".repeat(6_000), TranslationProvider.GOOGLE) {
                calls++
                entered.complete(Unit)
                awaitCancellation()
            }
        }
        entered.await()
        task.cancelAndJoin()
        assertEquals(1, calls)
        assertTrue(task.isCancelled)
        val cancelled = CancellationException("stopped")
        val thrown = runCatching {
            translateReaderChunks("a", TranslationProvider.GOOGLE) { throw cancelled }
        }.exceptionOrNull()
        assertTrue(thrown === cancelled)
    }
}
