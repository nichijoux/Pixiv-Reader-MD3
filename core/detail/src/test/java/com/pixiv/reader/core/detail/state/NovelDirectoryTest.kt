package com.pixiv.reader.core.detail.state

import com.pixiv.reader.core.data.asSeries
import com.pixiv.api.model.Novel
import com.pixiv.api.model.NovelSeriesDetail
import com.pixiv.api.model.NovelSeriesResp
import com.pixiv.api.model.Series
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.network.model.detailWork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelDirectoryTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
    private val filters = MutableStateFlow(FeedFilter())
    private val first = Novel(id = 11L)
    private val second = Novel(id = 9L, novel_ai_type = 2)
    private val page = NovelSeriesResp(NovelSeriesDetail(id = 7, content_count = 2), novels = listOf(first, second))

    @After fun close() = scope.cancel()

    @Test fun onlyPositiveSeriesIdsEnableNovelDetailLinks() {
        for (series in listOf(null, Series(), Series(id = -1, title = "旧记录"))) {
            assertNull(first.copy(series = series).detailWork().detailSeriesId)
        }
        assertEquals(7L, first.copy(series = Series(id = 7)).detailWork().detailSeriesId)
    }

    @Test fun terminalPreviewIsReusableAndFiltersCanChangeOffline() = runBlocking {
        val directory = NovelDirectory(scope, filters) { error("应复用已验证的首屏") }
        directory.reset(7L)
        directory.rememberFirstPage(7L, page.asSeries(7L))
        val complete = directory.load()
        assertTrue(complete.canExportWhole)
        val partial = complete.select(listOf(9L), Novel::id)!!
        assertEquals(first, directory.anchorFor(partial))
        filters.value = FeedFilter(content = ContentFilterConfig(hideAi = true))
        assertEquals(listOf(first), directory.load().chapters)
        assertFalse(directory.load().canExportWhole)
        assertEquals(null, directory.anchorFor(partial))
        assertEquals(null, directory.anchorFor(complete.select(null, Novel::id)!!))
        filters.value = FeedFilter(blockedWorks = setOf("novel:11"))
        assertEquals(listOf(second), directory.load().chapters)
        filters.value = FeedFilter()
        assertEquals(listOf(first, second), directory.load().chapters)
    }

    @Test fun incompletePreviewNeverMasksFailureOrMergesObsoleteRows() = runBlocking {
        var attempts = 0
        val directory = NovelDirectory(scope, filters) {
            if (++attempts == 1) error("断网")
            listOf(second)
        }
        directory.reset(7L)
        directory.rememberFirstPage(7L, page.copy(novels = listOf(first)).asSeries(7L))
        assertTrue(runCatching { directory.load() }.isFailure)
        directory.rememberFirstPage(7L, page.copy(next_url = "next").asSeries(7L))
        assertEquals(listOf(second), directory.load().chapters)
        assertEquals(2, attempts)
    }

    @Test fun lateDirectoryCannotOverwriteReopenedSeriesEvenWhenIdMatches() = runBlocking {
        val response = CompletableDeferred<List<Novel>>()
        val directory = NovelDirectory(scope, filters) { response.await() }
        directory.reset(7L)
        val old = async(start = CoroutineStart.UNDISPATCHED) { directory.load() }
        directory.reset(8L)
        directory.reset(7L)
        directory.rememberFirstPage(7L, page.asSeries(7L))
        response.complete(listOf(first))
        assertTrue(runCatching { old.await() }.exceptionOrNull() is CancellationException)
        assertEquals(listOf(first, second), directory.load().chapters)
    }
}
