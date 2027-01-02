package com.pixiv.reader.core.common.download

import com.pixiv.reader.core.common.format.renderIllustAuthorFolder
import com.pixiv.reader.core.common.format.renderIllustFileBaseName
import com.pixiv.reader.core.common.format.renderNovelFileName
import com.pixiv.reader.core.common.format.sanitizeFileName
import com.pixiv.reader.core.database.entity.DownloadStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DownloadTargetTest {
    @Test fun listRowsShareActionAndSearchRulesWithoutConvertingKeys() {
        val key = DownloadTarget("illust", 41, "", pageScope(1))
        for (state in listOf("queued", "running", "pending", "downloading", "done", "failed", "cancelled", "?")) {
            val row = DownloadRow(key, state, managed = false)
            assertEquals(key, row.target)
            assertEquals(state in setOf("queued", "running", "pending", "downloading"), row.canCancel)
            assertEquals(state in setOf("done", "failed", "cancelled", "?"), row.canRemove)
            assertEquals(state in setOf("failed", "cancelled"), row.canRetry)
            val batched = DownloadRow(key, state, managed = true)
            assertFalse(batched.canRetry || batched.canCancel || batched.canRemove)
            assertFalse(DownloadRow(key, state, managed = false, validSnapshot = false).canRetry)
        }
        assertTrue(matchesDownloadQuery("seR", null, null, null, "Series"))
        assertTrue(matchesDownloadQuery("41", null, null, 41, null))
        assertFalse(matchesDownloadQuery("4", null, null, 41, null))
        assertFalse(matchesDownloadQuery("0", null, null, 0, null))
    }

    @Test fun publishingRequiresCompleteBytesAndOneSafeLeafName() {
        assertTrue(completeFile(1))
        assertTrue(completeFile(9, 9))
        assertFalse(completeFile(0))
        assertFalse(completeFile(0, 0))
        assertFalse(completeFile(8, 9))
        assertFalse(completeFile(10, 9))
        assertEquals("p.1 (2).jpg", publicationName("p.1.jpg", 2))
        assertEquals("novel_41.txt", publicationName("novel.txt", 1, 41))
        assertEquals("novel_41_1.txt", publicationName("novel.txt", 2, 41))
        assertEquals("chapter_41", publicationName("chapter", 1, 41))
        assertEquals("_NuL (1).png", publicationName("NuL.png", 1))
        assertEquals("_lPt².pdf", publicationName("lPt².pdf"))
        assertEquals("company.txt", publicationName("company.txt"))
        assertEquals("中_文", publicationName("中\u0000文. "))
        for (name in listOf(".", "..", "../image", "a\\b", "c:photo", " ", "/")) {
            assertFailsWith<IllegalArgumentException> { publicationName(name) }
        }
    }

    @Test fun templateFieldsInsideTitlesAndAuthorsStayLiteral() {
        val pattern = "{title}-{author}-{id}-{date}-{favcount}-{unknown}"
        val expected = "{author}-{id}-{date}-41-2026-01-31-30-{unknown}"
        assertEquals(expected, renderNovelFileName(
            pattern, "{author}-{id}", "{date}", 41, null, "2026-01-31T14:00:00", 30,
        ))
        assertEquals("${expected}_p2", renderIllustFileBaseName(
            pattern, "{author}-{id}", "{date}", 88, 41, 1, 2, "2026-01-31T14:00:00", 30,
        ))
        assertEquals("{page}_41_p2", renderIllustFileBaseName("", "{page}", null, null, 41, 1, 2))
        assertEquals("}{41}{露{favcount}", renderNovelFileName("}{{id}}{露{title}", "{favcount}", null, 41, null))
        assertEquals("{series}_{author_id}_{page}", renderIllustFileBaseName(
            "{series}_{title}_{author}", "{author_id}", "{page}", 88, 41, 0, 1,
        ))
        assertEquals("{favcount}_41", renderNovelFileName(
            "{author}", "", null, 41, "{favcount}", favoriteCount = 9, fallbackTemplate = "{series}_{id}",
        ))
    }

    @Test fun templatesAndFoldersReplaceControlCharactersButRejectUnsafePublicationPaths() {
        assertEquals("甲_乙_丙_7", renderIllustAuthorFolder("甲\u0000乙\u0080丙", 7))
        assertEquals("甲_乙_丙", sanitizeFileName("甲\u001f乙\u007f丙"))
        for (separator in "\\/:*?\"<>|") {
            assertEquals("甲_乙", sanitizeFileName("甲${separator}乙"))
            assertFailsWith<IllegalArgumentException> { publicationName("甲${separator}乙") }
        }
    }

    @Test fun aNameLimitDoesNotCutAnExtensionHanCharacterInHalf() {
        val prefix = "文".repeat(79)
        assertEquals(prefix, sanitizeFileName(prefix + "𠮷"))
        assertEquals(prefix.take(47) + "_11", renderIllustAuthorFolder(prefix.take(47) + "𠮷", 11))
        assertEquals(prefix.take(73) + "_41_p1", renderIllustFileBaseName(
            "{title}", prefix.take(73) + "𠮷" + prefix, null, null, 41, 0, 3,
        ))
        assertEquals(prefix.take(76) + "_p1", renderIllustFileBaseName(
            "{title}", prefix.take(76) + "𠮷", null, null, 41, 0, 3,
        ))
        assertEquals(prefix.take(78) + "𠮷", sanitizeFileName(prefix.take(78) + "𠮷尾"))
    }

    @Test fun animationIdAndSuffixFitOnTheVeryFirstAttemptAndAfterCollisions() {
        val title = "聚".repeat(75) + "𠮷" + "集".repeat(3)
        val name = "${title}_${Long.MAX_VALUE}.gif"
        val retries = mutableListOf<String>()
        publishAvailable(name) { retries += it; it.takeIf { retries.size == 3 } }
        for ((index, candidate) in retries.withIndex()) {
            val suffix = if (index == 0) "" else " ($index)"
            assertEquals(publicationName(name, index), candidate)
            assertTrue(candidate.encodeToByteArray().size <= 255)
            assertTrue(candidate.endsWith("_${Long.MAX_VALUE}$suffix.gif"))
            assertTrue(title.startsWith(candidate.substringBefore('_')))
        }
        assertEquals(3, retries.size)
        assertEquals("_COM1  .zip", publicationName("COM1  .zip"))
        assertEquals("COM10.gif", publicationName("COM10.gif"))
    }

    @Test fun collisionSuffixFitsAlongsideUtf8StemAndPreservesTheExtension() {
        val id = Long.MAX_VALUE
        val end = "_${id}_9998.epub"
        val ascii = "a".repeat(80)
        assertEquals(ascii + end, publicationName("$ascii.epub", 9999, id))
        for (title in listOf("文".repeat(80), "字".repeat(74) + "𠮷" + "文".repeat(4))) {
            val name = publicationName("$title.epub", 9999, id)
            assertTrue(name.endsWith(end))
            assertTrue(name.encodeToByteArray().size <= 255)
            val stem = name.removeSuffix(end)
            assertTrue(stem.isNotEmpty() && title.startsWith(stem))
            assertFalse(stem.last().isHighSurrogate())
        }
        assertEquals("unknown", renderIllustAuthorFolder(" . . ", null))
        assertEquals("田".repeat(47), renderIllustAuthorFolder("田".repeat(47) + ".尾", null))
    }

    @Test fun eachCollisionKeepsTheSameBaseAndOnlyChangesTheLastSuffix() {
        val attempts = mutableListOf<String>()
        val selected = publishAvailable("nUL.集\u0000中.txt. ", 41) {
            attempts += it
            it.takeIf { attempts.size == 3 }
        }
        assertEquals(listOf("_nUL.集_中.txt", "_nUL.集_中_41.txt", "_nUL.集_中_41_1.txt"), attempts)
        assertEquals(attempts.last(), selected)
        assertFailsWith<IllegalArgumentException> { publishAvailable("../x") { error("非法路径不能尝试写入") } }
    }

    @Test fun hostStatesShareDecisionsButUnknownStatesNeverGrantRights() {
        val target = DownloadTarget("illust", 1, "", "page:0")
        for (state in listOf("queued", "running", "pending", "downloading", "done", "failed", "cancelled", "?")) {
            assertEquals(state in listOf("failed", "cancelled"), target.canRetry(state, false))
            assertEquals(state in listOf("queued", "running", "pending", "downloading"), target.canCancel(state, false))
            assertEquals(state == "running" || state == "downloading", target.canPublish(state, true))
            assertFalse(target.canRetry(state, true))
            assertFalse(target.canCancel(state, true))
            assertFalse(target.canPublish(state, false))
            assertFalse(mayEnqueue(state, false, true, false))
            assertFalse(mayEnqueue(state, true, false, false))
            assertFalse(mayEnqueue(state, false, false, true))
        }
        assertFalse(mayEnqueue("?", false, false, false))
        assertTrue(mayEnqueue(null, false, false, false))
        assertTrue(mayEnqueue("failed", false, false, false))
        assertEquals(DownloadStatus.DOWNLOADING, DownloadStatus.read("running"))
        assertFalse(ownsDownload(0, 0))
        assertFalse(ownsDownload(1, 2))
        assertFalse(ownsDownload(1, 1, false))
        assertTrue(ownsDownload(1, 1))
    }

    @Test fun formatsAndHostScopesDoNotCollapse() {
        val targets = listOf(
            DownloadTarget("illust", 41, downloadFormat("original"), ""),
            DownloadTarget("illust", 41, "", pageScope(0)),
            DownloadTarget("illust", 41, "", pageScope(1)),
            DownloadTarget("ugoira", 41, downloadFormat("mp4"), ""),
            DownloadTarget("ugoira", 41, "GIF", ""),
            DownloadTarget("novel", 41, downloadFormat("md"), ""),
            DownloadTarget("novel", 41, "EPUB", "series"),
            DownloadTarget("novel", 41, "EPUB", "partial"),
            DownloadTarget("novel", 41, "EPUB", "partial_" + "a".repeat(64)),
            DownloadTarget("series", 41, "EPUB", ""),
            DownloadTarget("series", 41, "EPUB", "chapters:2,1"),
        )
        assertTrue(targets.all { it.supported })
        assertEquals(targets.size, targets.distinct().size)
        for (scope in listOf("page:", "page:-1", "page:01", "page:2147483648", "1", "series")) {
            assertFalse(targets.first().copy(scope = scope).supported)
        }
        assertFalse(targets.last().copy(scope = "chapters:").supported)
        assertFalse(targets.last().copy(scope = "chapters:0,1").supported)
        assertFalse(targets.last().copy(format = "ZIP").supported)
    }
}
