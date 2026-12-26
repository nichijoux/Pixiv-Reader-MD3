package com.pixiv.reader.core.data

import com.pixiv.reader.core.network.AppRequests
import com.pixiv.api.model.Illust
import com.pixiv.api.model.IllustSeriesResp
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.Novel
import com.pixiv.api.model.NovelSeriesResp
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesRepositoryTest {
    private val generation = AtomicLong(1)
    private val novels = AtomicInteger()
    private val manga = AtomicInteger()
    private var fetchNovel: suspend (Long) -> NovelSeriesResp = { novel("novel-${novels.get()}") }
    private val unused = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AppApi::class.java)) { _, method, _ ->
        throw AssertionError(method.name)
    } as AppApi
    private val api = object : AppApi by unused {
        override suspend fun getNovelSeries(seriesId: Long, lastOrder: Int?): NovelSeriesResp {
            novels.incrementAndGet()
            return fetchNovel(seriesId)
        }

        override suspend fun getIllustSeries(seriesId: Long, lastOrder: Int?): IllustSeriesResp {
            val urls = ImageUrls(medium = "manga-${manga.incrementAndGet()}")
            return IllustSeriesResp(illust_series_first_illust = Illust(id = 1, image_urls = urls))
        }
    }
    private val repository = SeriesRepository({ AppRequests(api) }, generation::get) { error("不应请求目录") }

    private fun novel(cover: String) = NovelSeriesResp(
        novel_series_first_novel = Novel(id = 1, image_urls = ImageUrls(square_medium = cover)),
    )

    @Test
    fun explicitDetailsRefreshBothCachesAndSessionChangeDropsBoth() = runBlocking {
        val ids = listOf(1L)
        val infos = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
        val covers = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
        repository.fillSeries(ids, infos)
        repository.fillSeries(ids, covers, novel = false)
        assertEquals("novel-1", infos.value[1]?.coverUrl)
        assertEquals("manga-1", covers.value[1]?.coverUrl)
        assertEquals("novel-2", repository.novel(1).firstInSeries?.seriesCover())
        repository.manga(1)
        repository.fillSeries(ids, infos)
        repository.fillSeries(ids, covers, novel = false)
        assertEquals("novel-2", infos.value[1]?.coverUrl)
        assertEquals("manga-2", covers.value[1]?.coverUrl)
        assertEquals(2, novels.get())
        assertEquals(2, manga.get())

        generation.incrementAndGet()
        val newInfos = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
        val newCovers = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
        repository.fillSeries(ids, newInfos)
        repository.fillSeries(ids, newCovers, novel = false)
        assertEquals("novel-3", newInfos.value[1]?.coverUrl)
        assertEquals("manga-3", newCovers.value[1]?.coverUrl)
    }

    @Test
    fun sameIdInNewSessionDoesNotJoinOldPrefetchOrReceiveLateResults() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val late = CompletableDeferred<NovelSeriesResp>()
        fetchNovel = {
            if (novels.get() == 1) {
                started.complete(Unit)
                late.await()
            } else {
                novel("current")
            }
        }
        val old = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
        val pending = async { repository.fillSeries(listOf(1, 2), old, concurrency = 1) }
        withTimeout(5_000) { started.await() }
        generation.incrementAndGet()
        val current = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
        try {
            withTimeout(5_000) { repository.fillSeries(listOf(1), current) }
            assertEquals("current", current.value[1]?.coverUrl)
        } finally {
            late.complete(novel("obsolete"))
        }
        pending.await()
        assertTrue(old.value.isEmpty())
        val reopened = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
        repository.fillSeries(listOf(1), reopened)
        assertEquals(current.value, reopened.value)
        assertEquals(2, novels.get())
    }

    @Test
    fun lateDetailCannotWarmNewSessionAndManualRefreshRetainsLastSuccessOnFailure() = runBlocking {
        fetchNovel = {
            generation.incrementAndGet()
            novel("obsolete")
        }
        assertTrue(runCatching { repository.novel(1) }.exceptionOrNull() is CancellationException)
        val target = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
        fetchNovel = { novel("current") }
        repository.fillSeries(listOf(1), target)
        assertEquals("current", target.value[1]?.coverUrl)
        fetchNovel = { error("offline") }
        repository.fillSeries(listOf(1), target, forceRefresh = true)
        assertEquals("current", target.value[1]?.coverUrl)
        fetchNovel = { novel("refreshed") }
        repository.fillSeries(listOf(1), target, forceRefresh = true)
        assertEquals("refreshed", target.value[1]?.coverUrl)
        assertEquals(4, novels.get())
    }
}
