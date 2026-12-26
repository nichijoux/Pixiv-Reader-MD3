package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.model.BatchProgress
import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.MetaPage
import com.pixiv.api.model.MetaSinglePage
import com.pixiv.api.model.Novel
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.model.BatchIssue
import com.pixiv.reader.core.common.model.BatchItemResult
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.pixiv.reader.testing.DownloadSamples

class BatchDownloadCoreTest {
    @Test fun restoreRechecksCompletionAndRetryRollsBackIfTheAccountChanges() = runTest {
        val spec = BatchDownloadSpec(22, "author")
        var account = 5L
        var saved = spec.progress(13, BatchStage.RUNNING)
        var dispatched = false
        val scheduler = BatchScheduler<BatchProgress>(
            account = { account },
            owner = { 5L },
            progress = { it },
            activeId = { _, _ -> null },
            read = { saved },
            schedule = { _, _ -> dispatched = true },
        )
        scheduler.restore(13, running = {
            saved = saved.copy(status = BatchStage.DONE)
            false
        })
        assertEquals(BatchStage.DONE, saved.status)
        val failed = saved.copy(status = BatchStage.PARTIAL_FAILED, failedCount = 1)
        saved = failed
        assertFalse(scheduler.retry(
            13,
            prepare = { _, next ->
                account++
                saved = next
                next
            },
            rollback = { before, submitted, _ ->
                assertEquals(submitted, saved)
                saved = before
            },
        ))
        assertEquals(failed, saved)
        assertFalse(dispatched)
    }

    @Test fun deferredLastAttemptKeepsOneTryAndCannotReviveAnOldGeneration() = runTest {
        val events = mutableListOf<String>()
        var generation = 1
        val run = AuthorBatchRun(current = { true }, validGeneration = { generation == 1 }, attempts = 3) {
            events += "${it.stage}:${it.issue}:${it.delayMs}"
        }
        val limiter = DownloadRateLimiter({ 0L }, { 0.0 })
        val continued = run.item(
            previous = 2,
            execute = { throw HttpDownloadException(429, 60_000L) },
            retry = { error, attempt -> limiter.retry(error, RateLimitSource.IMAGE_CDN, attempt) },
            pause = { reason, count ->
                assertEquals(BatchIssue.RATE_LIMITED, reason.issue)
                events += "pending:$count"
            },
        ) { _, _, _ -> error("cooldown must not count the work") }
        assertFalse(continued)
        assertEquals(listOf("pending:2", "${BatchStage.WAITING_RETRY}:RATE_LIMITED:60000"), events)
        assertFalse(run.item(
            execute = { attempt ->
                if (attempt == 1) {
                    generation++
                    throw java.io.IOException()
                }
                BatchItemResult.SAVED
            },
            retry = { _, _ -> BatchRetry() },
        ) { _, _, _ -> error("stale item") })
        assertEquals(2, events.size)
    }

    @Test fun hiddenAndWrongAuthorCandidatesDoNotConsumeTheQuota() {
        val spec = BatchDownloadSpec(37, "test", maxPerCategory = 1)
        val same = Illust(38, user = User(37))
        val page = UserWorksPaginator.illustrations(
            AuthorScan(spec.targetUserId, spec.options), ScanCursor("illust"), listOf(same.copy(user = User(8)), same.copy(is_muted = true),
                same.copy(visible = false), same.copy(title = "shown")), "more", emptySet(),
        )
        assertEquals("shown", page.items.single().title)
        assertNull(page.nextUrl)
        val book = Novel(39, user = User(37))
        val novels = UserWorksPaginator.novels(
            AuthorScan(spec.targetUserId, spec.options), ScanCursor("novel"), listOf(book.copy(user = User(9)), book.copy(visible = false),
                book.copy(is_muted = true), book.copy(title = "shown")), "more", emptySet(),
        )
        assertEquals("shown", novels.items.single().title)
    }

    @Test fun sharedQuotaCountsOnlyDistinctEligibleWorks() {
        val items = DownloadSamples.authorWorks.map { id ->
            Illust(id, type = if (id == DownloadSamples.animation) "ugoira" else "illust",
                x_restrict = if (id == DownloadSamples.adult) 1 else 0, user = User(id = 37L))
        }
        val spec = BatchDownloadSpec(37, "test", excludeR18 = true, maxPerCategory = DownloadSamples.quota)
        val page = UserWorksPaginator.illustrations(
            AuthorScan(spec.targetUserId, spec.options), ScanCursor("illust"), items, "next", emptySet(),
        )
        assertEquals(DownloadSamples.accepted, page.items.map { it.target.id })
        assertNull(page.nextUrl)
        assertFalse(page.stalled)
    }

    @Test
    fun cancelWaitsForSlowWriterToReleaseClaim() = runTest {
        val registry = DownloadClaimRegistry()
        val keys = listOf("video", "frames")
        val writer = launch(start = CoroutineStart.UNDISPATCHED) {
            registry.withClaims(keys) { awaitCancellation() }
        }
        assertEquals(ClaimOutcome.Busy, registry.withClaim("frames") { true })
        val pending = async { registry.withClaim("video", waitForRelease = true) { true } }
        kotlinx.coroutines.delay(2500)
        assertFalse(pending.isCompleted)
        writer.cancelAndJoin()
        assertEquals(ClaimOutcome.Acquired(true), pending.await())
        assertEquals(ClaimOutcome.Acquired(true), registry.withClaims(keys) { true })
    }

    @Test
    fun `BatchDownloadSpec JSON 往返一致`() {
        val spec = BatchDownloadSpec(
            targetUserId = 12345L,
            targetUserName = "画师A",
            targetUserAvatarUrl = "https://example.com/a.jpg",
            includeIllust = true,
            includeManga = false,
            includeNovel = true,
            novelFormat = "TXT",
            maxPerCategory = 50,
            skipExisting = false,
            excludeR18 = true,
            unmeteredOnly = true,
        )
        val decoded = BatchDownloadSpec.fromJson(spec.toJson())
        assertEquals(spec, decoded)
    }

    @Test
    fun `多页插画仅下载单页或残留 part 不得误判为完整`() {
        val dir = Files.createTempDirectory("pixiv_integrity_test").toFile()
        try {
            assertEquals(IntegrityResult.MISSING, DownloadIntegrityChecker.checkIllustDir(dir, 3))

            // 模拟查看器单页下载：只存在 p_1.jpg
            File(dir, "p_1.jpg").writeBytes(byteArrayOf(1, 2, 3))
            assertEquals(IntegrityResult.INCOMPLETE, DownloadIntegrityChecker.checkIllustDir(dir, 3))

            // 补全 p_2 / p_3，但 p_3 残留 .part
            File(dir, "p_2.jpg").writeBytes(byteArrayOf(1, 2, 3))
            File(dir, "p_3.jpg").writeBytes(byteArrayOf(1, 2, 3))
            val part = File(dir, "p_3.jpg.part").apply { writeBytes(byteArrayOf(9)) }
            assertEquals(IntegrityResult.INCOMPLETE, DownloadIntegrityChecker.checkIllustDir(dir, 3))

            // 移除 .part 后判完整
            part.delete()
            assertEquals(IntegrityResult.COMPLETE, DownloadIntegrityChecker.checkIllustDir(dir, 3))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `分页扫描按筛选后计数并跳过动图与 R18 且检测游标停滞`() {
        val spec = BatchDownloadSpec(
            targetUserId = 10L,
            targetUserName = "Author",
            includeIllust = true,
            includeManga = false,
            includeNovel = true,
            maxPerCategory = 2,
            excludeR18 = true,
        )
        val page1 = listOf(
            Illust(id = 1L, title = "ugoira", type = "ugoira", page_count = 1),
            Illust(id = 2L, title = "r18", type = "illust", x_restrict = 1, page_count = 1),
            Illust(id = 3L, title = "ok1", type = "illust", x_restrict = null, page_count = 2),
            Illust(id = 3L, title = "dup", type = "illust", x_restrict = 0, page_count = 2),
        )
        val seen = mutableSetOf<String>()
        val out1 = UserWorksPaginator.illustrations(
            AuthorScan(spec.targetUserId, spec.options, seen),
            ScanCursor(BatchDownloadEntity.PHASE_ILLUST, null, 0),
            illusts = page1,
            next = "https://api/next?p=2",
            visited = emptySet(),
        )
        assertEquals(1, out1.items.size)
        assertEquals(3L, out1.items[0].target.id)
        assertEquals(BatchDownloadEntity.PHASE_ILLUST, out1.nextPhase)
        assertEquals("https://api/next?p=2", out1.nextUrl)
        assertEquals(1, out1.nextCollectedInPhase)
        assertFalse(out1.stalled)

        // 第二页游标停滞检测
        val stalled = UserWorksPaginator.illustrations(
            AuthorScan(spec.targetUserId, spec.options, seen),
            ScanCursor(BatchDownloadEntity.PHASE_ILLUST, "https://api/next?p=2", 1),
            illusts = emptyList(),
            next = "https://api/next?p=2",
            visited = setOf("https://api/next?p=2"),
        )
        assertTrue(stalled.stalled)

        // 达上限后自动切入下一阶段 novel
        val out2 = UserWorksPaginator.illustrations(
            AuthorScan(spec.targetUserId, spec.options, seen),
            ScanCursor(BatchDownloadEntity.PHASE_ILLUST, "https://api/next?p=2", 1),
            illusts = listOf(
                Illust(id = 4L, title = "ok2", type = "illust", x_restrict = 0, page_count = 1),
                Illust(id = 5L, title = "overflow", type = "illust", x_restrict = 0, page_count = 1),
            ),
            next = "https://api/next?p=3",
            visited = setOf("https://api/next?p=2"),
        )
        assertEquals(1, out2.items.size)
        assertEquals(4L, out2.items[0].target.id)
        assertEquals(BatchDownloadEntity.PHASE_NOVEL, out2.nextPhase)
        assertNull(out2.nextUrl)
        assertEquals(0, out2.nextCollectedInPhase)
    }

    @Test
    fun `小说分页正确过滤 R18 与 is_x_restricted`() {
        val spec = BatchDownloadSpec(
            targetUserId = 10L,
            targetUserName = "Author",
            includeIllust = false,
            includeManga = false,
            includeNovel = true,
            novelFormat = "EPUB",
            maxPerCategory = 20,
            excludeR18 = true,
        )
        val seen = mutableSetOf<String>()
        val out = UserWorksPaginator.novels(
            AuthorScan(spec.targetUserId, spec.options, seen), ScanCursor(BatchDownloadEntity.PHASE_NOVEL),
            novels = listOf(
                Novel(id = 101L, title = "r18_flag", is_x_restricted = true),
                Novel(id = 102L, title = "r18g", x_restrict = 2),
                Novel(id = 103L, title = "safe", x_restrict = 0),
            ),
            next = null,
            visited = emptySet(),
        )
        assertEquals(1, out.items.size)
        assertEquals(103L, out.items[0].target.id)
        assertEquals("EPUB", out.items[0].target.format)
        assertEquals(BatchDownloadEntity.PHASE_DONE, out.nextPhase)
    }

    @Test
    fun `Illust 元数据编解码保留多页原图与作者信息`() {
        val multi = Illust(
            id = 88L,
            title = "Multi",
            create_date = "2026-04-03T18:00:00+09:00",
            type = "manga",
            image_urls = ImageUrls(medium = "https://img/m.jpg"),
            meta_pages = listOf(
                MetaPage(ImageUrls(large = "https://img/1_l.jpg", original = "https://img/1_o.jpg")),
                MetaPage(ImageUrls(large = "https://img/2_l.jpg", original = "https://img/2_o.jpg")),
            ),
            user = User(id = 777L, name = "Maker"),
            page_count = 2,
            width = 1200,
            height = 1600,
        )
        val decoded = UserWorksPaginator.decodeIllustMeta(UserWorksPaginator.encodeIllustMeta(multi))
        assertNotNull(decoded)
        assertEquals(88L, decoded!!.id)
        assertEquals(multi.create_date, decoded.create_date)
        assertEquals(2, decoded.page_count)
        assertEquals(2, decoded.meta_pages?.size)
        assertEquals("https://img/2_o.jpg", decoded.meta_pages!![1].image_urls?.original)
        assertEquals(777L, decoded.user?.id)

        val single = Illust(
            id = 89L,
            title = "Single",
            type = "illust",
            image_urls = ImageUrls(medium = "https://img/s_m.jpg", large = "https://img/s_l.jpg"),
            meta_single_page = MetaSinglePage(original_image_url = "https://img/s_o.jpg"),
            page_count = 1,
        )
        val decodedSingle = UserWorksPaginator.decodeIllustMeta(UserWorksPaginator.encodeIllustMeta(single))
        assertEquals("https://img/s_o.jpg", decodedSingle?.meta_single_page?.original_image_url)
    }

    @Test
    fun `动图的 ZIP 和 MP4 任务不能抢占或释放对方的帧目录`() = runTest {
        val registry = DownloadClaimRegistry()
        val framesKey = ArtifactKey.ugoiraFramesLock(100L)
        val zipToken = ClaimToken()
        val mp4Token = ClaimToken()
        assertTrue(registry.tryClaim(framesKey, zipToken))
        assertFalse(registry.tryClaim(framesKey, mp4Token))
        registry.release(framesKey, mp4Token)
        assertFalse(registry.tryClaim(framesKey, mp4Token))
        registry.release(framesKey, zipToken)
        assertEquals(ClaimOutcome.Acquired("ok"), registry.withClaim(framesKey) { "ok" })
        assertTrue(registry.tryClaim(framesKey, mp4Token))
        registry.release(framesKey, mp4Token)
    }

    @Test
    fun `DownloadRateLimiter 尊重长 Retry-After 且正确区分 CDN 403 与 App API 鉴权失效`() = runTest {
        var clock = 1_000L
        val limiter = DownloadRateLimiter(nowMs = { clock }, jitterFraction = { 0.0 })
        val recorded = limiter.recordRateLimit(RateLimitSource.APP_API, retryAfterMs = 1_800_000L, attempt = 1)
        assertEquals(1_800_000L, recorded)
        val deferred = limiter.awaitOrDefer(RateLimitSource.APP_API, maxInlineWaitMs = 30_000L)
        assertEquals(1_800_000L, deferred)

        clock += 1_800_000L
        assertEquals(0L, limiter.remainingCooldownMs(RateLimitSource.APP_API))

        assertTrue(DownloadRateLimiter.isAppAuthFailure(401, RateLimitSource.APP_API))
        assertTrue(DownloadRateLimiter.isAppAuthFailure(403, RateLimitSource.APP_API))
        assertFalse(DownloadRateLimiter.isAppAuthFailure(403, RateLimitSource.IMAGE_CDN))
        assertTrue(DownloadRateLimiter.isPermanentClientError(403, RateLimitSource.IMAGE_CDN))
    }

    @Test
    fun `HTTP 头解析支持秒数 Retry-After、416 总长与 206 Content-Range 起点校验`() {
        assertEquals(12_000L, parseRetryAfterHeaderMs("12"))
        assertNull(parseRetryAfterHeaderMs("invalid"))
        assertEquals(98765L, parseUnsatisfiedTotalLength("bytes */98765"))
        assertNull(parseUnsatisfiedTotalLength("bytes */*"))

        val range = parsePartialContentRange("bytes 100-199/500")
        assertNotNull(range)
        assertEquals(100L, range!!.start)
        assertEquals(199L, range.end)
        assertEquals(500L, range.total)
        assertNull(parsePartialContentRange("bytes 200-100/500"))
        assertNull(parsePartialContentRange("invalid"))
    }
}
