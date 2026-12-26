package com.pixiv.reader.core.data

import com.pixiv.reader.core.common.model.SeriesDetailInfo
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 并发去重与缓存命中回归：旧实现（eager async + 无条件 remove）会重复发请求并误删胜者表项。 */
class SeriesDetailCacheTest {
    private val old = SeriesDetailInfo("old", null, false)
    private val updated = SeriesDetailInfo("updated", null, true)

    @Test
    fun readsAffectEvictionButDoNotExtendTheExpiryTime() = runBlocking {
        var now = 0L
        val cache = SeriesDetailCache(maxEntries = 2, ttlMillis = 10) { now }
        cache.put(1, old)
        cache.put(2, old)
        now = 9
        assertEquals(old, cache.getOrFetch(1) { error("未到期") })
        cache.put(3, updated)
        assertNull(cache.get(2))
        assertEquals(old, cache.get(1))
        now = 10
        assertNull(cache.get(1))
        assertEquals(updated, cache.get(3))
        assertEquals(updated, cache.getOrFetch(1) { updated })
        now = 19
        assertEquals(updated, cache.get(1))
        assertNull(cache.get(3))
    }

    @Test
    fun expiredEntriesBackfillImmediatelyAndRetryAfterFailureEvenWhenDisplayed() = runBlocking {
        var now = 0L
        val cache = SeriesDetailCache(ttlMillis = 10) { now }
        val loader = SeriesDetailLoader(cache)
        val target = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
        cache.put(1, old)
        now = 10
        val errors = mutableListOf<Long>()
        loader.backfillInfos(target, listOf(1, 1), onError = { id, _ -> errors += id }) {
            assertEquals(old, target.value[1])
            error("offline")
        }
        assertEquals(listOf(1L), errors)
        assertEquals(old, target.value[1])
        assertNull(cache.get(1))
        loader.backfillInfos(target, listOf(1)) { updated }
        assertEquals(updated, target.value[1])
        assertEquals(updated, cache.get(1))
    }

    @Test
    fun paginationDoesNotRefetchEvictedRowsAndExplicitRefreshBypassesDisplayedRows() = runBlocking {
        val loader = SeriesDetailLoader(SeriesDetailCache(maxEntries = 1))
        val target = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
        val calls = mutableListOf<Long>()
        loader.backfillInfos(target, listOf(1, 2), concurrency = 1) { id ->
            calls += id
            old
        }
        loader.backfillInfos(target, listOf(1, 2, 3), concurrency = 1) { id ->
            calls += id
            old
        }
        assertEquals(listOf(1L, 2L, 3L), calls)
        loader.backfillInfos(target, listOf(3, 3, 1), concurrency = 1, forceRefresh = true) { id ->
            calls += id
            updated
        }
        assertEquals(listOf(1L, 2L, 3L, 3L, 1L), calls)
        assertEquals(mapOf(1L to updated, 2L to old, 3L to updated), target.value)
    }

    @Test
    fun concurrentRefreshesShareWorkAndAnOlderRequestCannotRemoveTheReplacement() = runBlocking {
        val cache = SeriesDetailCache(maxEntries = 1)
        val first = CompletableDeferred<SeriesDetailInfo>()
        val second = CompletableDeferred<SeriesDetailInfo>()
        val obsolete = async(start = CoroutineStart.UNDISPATCHED) { cache.getOrFetch(1) { first.await() } }
        cache.put(1, updated)
        cache.put(2, updated)
        val replacement = async(start = CoroutineStart.UNDISPATCHED) {
            cache.getOrFetch(1, forceRefresh = true) { second.await() }
        }
        first.complete(old)
        assertNull(obsolete.await())
        assertNull(cache.get(1))
        val another = async(start = CoroutineStart.UNDISPATCHED) {
            cache.getOrFetch(1, forceRefresh = true) { error("重复请求") }
        }
        second.complete(updated)
        assertEquals(updated, replacement.await())
        assertEquals(updated, another.await())
        assertEquals(updated, cache.get(1))
    }

    @Test
    fun explicitDetailWinsOverPendingPrefetch() = runBlocking {
        val cache = SeriesDetailCache()
        val started = CompletableDeferred<Unit>()
        val result = CompletableDeferred<SeriesDetailInfo>()
        val pending = async {
            cache.getOrFetch(1L) {
                started.complete(Unit)
                result.await()
            }
        }
        started.await()
        val fresh = SeriesDetailInfo("fresh", null, false)
        cache.put(1L, fresh)
        result.complete(SeriesDetailInfo("old", null, false))
        assertEquals(fresh, pending.await())
        assertEquals(fresh, cache.get(1L))
    }

    @Test
    fun sameIdKeepsMangaAndNovelIndependent() = runBlocking {
        val caches = SeriesCaches(1L, { error("不应请求网络") }) { true }
        val novel = SeriesDetailInfo("novel", null, false)
        val manga = SeriesDetailInfo("manga", null, false)
        val novelInfos = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
        val mangaInfos = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
        caches.novelCache.getOrFetch(1L) { novel }
        caches.manga.backfillInfos(mangaInfos, listOf(1L)) { manga }
        caches.novels.backfillInfos(novelInfos, listOf(1L)) { error("expected cache hit") }
        assertEquals(novel, novelInfos.value[1L])
        assertEquals(manga, mangaInfos.value[1L])
    }

    @Test
    fun `并发调用同一 seriesId 只发一次请求且结果一致`() = runBlocking {
        val cache = SeriesDetailCache()
        val calls = AtomicInteger(0)
        val expected = SeriesDetailInfo(coverUrl = "cover", caption = "caption", isConcluded = false)

        val results = (1..5).map {
            async {
                cache.getOrFetch(42L) {
                    calls.incrementAndGet()
                    // 拉长请求窗口，确保 5 个调用方都进入并发竞争区间
                    delay(200)
                    expected
                }
            }
        }.awaitAll()

        assertEquals("并发去重后应只发一次网络请求", 1, calls.get())
        results.forEach { assertEquals(expected, it) }
    }

    @Test
    fun `失败或空结果不阻塞同一系列重试`() = runBlocking {
        val cache = SeriesDetailCache()
        val failed = runCatching { cache.getOrFetch(7L) { error("失败") } }
        assertTrue(failed.isFailure)
        assertEquals(null, cache.getOrFetch(7L) { null })
        val expected = SeriesDetailInfo("cover", null, false)
        assertEquals(expected, cache.getOrFetch(7L) { expected })
        assertEquals(expected, cache.get(7L))
    }

    @Test
    fun `命中缓存后不再执行 fetcher`() = runBlocking {
        val cache = SeriesDetailCache()
        val calls = AtomicInteger(0)
        val expected = SeriesDetailInfo(coverUrl = "c", caption = null, isConcluded = true)

        val first = cache.getOrFetch(7L) {
            calls.incrementAndGet()
            expected
        }
        val second = cache.getOrFetch(7L) {
            calls.incrementAndGet()
            expected
        }

        assertEquals(expected, first)
        assertEquals(expected, second)
        assertEquals("缓存命中不应再请求", 1, calls.get())
        assertTrue("同步查询也应命中缓存", cache.get(7L) === expected)
    }
}
