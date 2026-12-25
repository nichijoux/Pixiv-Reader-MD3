package com.pixiv.reader.feature.comic.state

import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.model.ComicChapter
import com.pixiv.reader.core.common.model.ComicChapterEntry
import com.pixiv.reader.core.common.model.ComicDetails
import com.pixiv.reader.core.common.model.ComicFront
import com.pixiv.reader.core.common.model.ComicTile
import com.pixiv.reader.core.network.comic.ComicSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ComicStateTest {
    private val first = ComicChapter(1, "第一话", null, true, "/viewer/stories/1")
    private val second = ComicChapterEntry("readable", first.copy(id = 2, viewerPath = "/viewer/stories/2"))
    private val book = ComicDetails(7, "海", null, null, 2, 0, emptyList(), emptyList(), null, first)
    private val row = ComicTile(7, "海", null, null, 2)

    private open class Site : ComicSource {
        override suspend fun front() = ComicFront(emptyList(), emptyList())
        override suspend fun labels() = listOf("全部", "日常")
        override suspend fun rankings(label: String, weekly: Boolean): List<ComicTile> = error("不应读取榜单")
        override suspend fun find(text: String, page: Int): List<ComicTile> = error("不应搜索")
        override suspend fun work(id: Long): ComicDetails = error("不应读取详情")
        override suspend fun chapters(id: Long, ascending: Boolean): List<ComicChapterEntry> = error("不应读取目录")
    }

    @Test fun emptyLabelsRetryRankingFailureAndLateWeeklyResultAreIndependentOfTop() = runTest {
        var labels = 0
        var top = 0
        var failed = true
        val late = CompletableDeferred<List<ComicTile>>()
        val calls = mutableListOf<Pair<String, Boolean>>()
        val site = object : Site() {
            override suspend fun front() = super.front().also { top++ }
            override suspend fun labels() = if (++labels == 1) emptyList() else super.labels()
            override suspend fun rankings(label: String, weekly: Boolean): List<ComicTile> {
                calls += label to weekly
                if (failed) error("离线")
                return if (weekly) withContext(NonCancellable) { late.await() } else listOf(row)
            }
        }
        var notices = 0
        val home = ComicHome(this, site, label = "旧标签") { notices++ }
        home.start()
        runCurrent()
        assertIs<LoadState.Content<*>>(home.top.result.value)
        assertIs<LoadState.Error>(home.ranking.value.loadState)
        assertTrue(calls.isEmpty())
        home.retry()
        runCurrent()
        assertIs<LoadState.Error>(home.ranking.value.loadState)
        assertEquals("全部", home.ranking.value.selectedLabel)
        failed = false
        home.selectLabel("日常")
        runCurrent()
        home.selectRankingMode(ComicRankingMode.POPULARITY)
        runCurrent()
        late.complete(emptyList())
        runCurrent()
        assertEquals(LoadState.Content(listOf(row)), home.ranking.value.loadState)
        assertEquals(listOf("全部" to true, "日常" to true, "日常" to false), calls)
        failed = true
        home.refreshRanking()
        runCurrent()
        assertEquals(1, notices)
        assertFalse(home.rankingRefreshing.value)
        assertEquals(LoadState.Content(listOf(row)), home.ranking.value.loadState)
        assertEquals(1, top)
        assertEquals(2, labels)
    }

    @Test fun directoryRetryOnlyReversesCachedOrderAndKeepsStricterPermission() = runTest {
        var detailCalls = 0
        val requests = mutableListOf<Pair<Long, Boolean>>()
        val site = object : Site() {
            override suspend fun work(id: Long) = book.also { detailCalls++ }
            override suspend fun chapters(id: Long, ascending: Boolean): List<ComicChapterEntry> {
                requests += id to ascending
                if (requests.size == 1) error("目录失败")
                return listOf(ComicChapterEntry("readable", first), second, ComicChapterEntry("not_publishing", first), second)
            }
        }
        val controller = ComicWorkController(backgroundScope, site, 7)
        controller.start()
        runCurrent()
        assertEquals(LoadState.Content(book), controller.work.result.value)
        assertIs<LoadState.Error>(controller.chapters.value.loadState)
        controller.retry()
        runCurrent()
        fun order() = (controller.chapters.value.loadState as LoadState.Content).data.map { it.episode?.id }
        assertEquals(listOf(1L, 2L), order())
        assertNull(controller.chapters.value.readableChapter(1, first))
        assertEquals(second.episode, controller.chapters.value.readableChapter(2, first))
        controller.toggleOrder()
        runCurrent()
        assertFalse(controller.chapters.value.ascending)
        assertEquals(listOf(2L, 1L), order())
        assertNull(controller.chapters.value.readableChapter(1, first))
        assertEquals(listOf(7L to true, 7L to true), requests)
        assertEquals(1, detailCalls)
    }

    @Test fun mismatchedWorkCannotReplaceDetailOrInvalidateSuccessfulDirectory() = runTest {
        var reads = 0
        var lists = 0
        val site = object : Site() {
            override suspend fun work(id: Long) = if (++reads == 1) book.copy(id = id + 1) else book
            override suspend fun chapters(id: Long, ascending: Boolean) = listOf(second).also { lists++ }
        }
        val controller = ComicWorkController(backgroundScope, site, 7)
        controller.start()
        runCurrent()
        assertIs<LoadState.Error>(controller.work.result.value)
        controller.retry()
        runCurrent()
        assertEquals(LoadState.Content(book), controller.work.result.value)
        val invalid = ComicWorkController(backgroundScope, site, 0)
        invalid.start()
        runCurrent()
        assertIs<LoadState.Error>(invalid.work.result.value)
        assertIs<LoadState.Error>(invalid.chapters.value.loadState)
        assertEquals(2, reads)
        assertEquals(1, lists)
    }

    @Test fun onlyReadableMatchingChaptersMayOpenOfficialViewer() {
        val row = ComicChapterEntry("readable", first.copy(viewerPath = null))
        val page = ComicChaptersPage(loadState = LoadState.Content(listOf(row)))
        val locked = first.copy(isReadable = false)
        assertNull(page.readableChapter(1, locked))
        assertFalse(row.canRead(locked))
        assertNull(page.readableChapter(2, first))
        assertEquals("https://comic.pixiv.net/viewer/stories/1", page.readableChapter(1, first)?.officialPage())
        assertNull(locked.officialPage())
        for (path in listOf(null, "/viewer/stories/2", "//invalid.test/", "/viewer/stories/1?x#y", "/viewer/stories/1?\n")) {
            assertNull(first.copy(viewerPath = path).officialPage())
        }
    }

    @Test fun searchSkipsBusyDuplicatesAndUsesRawLengthForTheNextPage() = runTest {
        assertNull(comicSearchTerm(" ", "窗", false))
        assertNull(comicSearchTerm(" 窗 ", "窗", true))
        assertEquals("窗", comicSearchTerm(" 窗 ", "窗", false))
        assertEquals("海", comicSearchTerm(" 海 ", "窗", true))
        for (size in listOf(0, 29, 30, 31)) {
            val result = comicResultPage("海", null) { keyword, number ->
                assertEquals("海", keyword)
                assertEquals(1, number)
                List(size) { row }
            }
            assertEquals(size, result.items.size)
            assertEquals(if (size >= 30) "page:2" else null, result.next)
        }
        val empty = comicResultPage("窗", "page:2") { _, number ->
            assertEquals(2, number)
            emptyList<ComicTile>()
        }
        assertNull(empty.next)
        for (cursor in listOf("page:0", "page:1", "page:-2", "other:2")) {
            assertFailsWith<IllegalArgumentException> { comicResultPage("窗", cursor) { _, _ -> listOf(row) } }
        }
    }
}
