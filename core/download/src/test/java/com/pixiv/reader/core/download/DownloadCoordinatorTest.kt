package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.download.novelScopeKey
import com.pixiv.reader.core.database.dao.NovelExportRow
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class DownloadCoordinatorTest {
    @Test fun retryOfAnUnknownOrOwnedTargetCannotSchedule() = runTest {
        for (invalid in listOf(
            entry.copy(activeBatchId = 8L), entry.copy(targetType = "unknown"),
            entry.copy(targetId = 0), entry.copy(targetType = "ugoira", format = "TXT", scopeKey = ""),
            entry.copy(targetType = "illust", scopeKey = "page:1", format = "", payloadJson = """{"downloadPageIndex":0}"""),
        )) {
            val previous = invalid.copy(status = "failed")
            assertEquals(Submission.BUSY, submitDownload(
                previous, claims, { false }, { previous }, { error("invalid write") }, { false }, { error("invalid retry") },
            ))
        }
    }

    @Test fun seriesRetryPreservesTheRealAnchorAndDoesNotRequeueAnActiveSibling() = runTest {
        val payload = """{"chapterIds":[8,9]}"""
        val pending = entry.copy(seriesId = 3, scopeKey = novelScopeKey(3, listOf(9L, 8L)), payloadJson = payload)
        val legacy = pending.copy(targetId = 8, scopeKey = "partial", status = "failed")
        val failed = NovelExportRow(8, 3, "TXT", "partial", "failed", payload)
        val active = failed.copy(targetId = 9, scopeKey = pending.scopeKey, status = "pending")
        for (request in listOf(pending, pending.copy(status = "failed"))) {
            assertNull(selectNovelSubmission(request, listOf(failed, active)) { error("active duplicate") })
        }
        val unrelated = listOf(active.copy(format = "EPUB"), active.copy(seriesId = 4),
            active.copy(scopeKey = "series"), active.copy(scopeKey = novelScopeKey(3, listOf(9L))))
        assertSame(pending, selectNovelSubmission(pending, unrelated) { error("different work") })
        assertSame(legacy, selectNovelSubmission(pending, listOf(failed)) { assertEquals(failed, it); legacy })
        val explicit = pending.copy(status = "failed")
        assertSame(explicit, selectNovelSubmission(explicit, listOf(failed)) { error("explicit key") })
        for (changed in listOf(null, legacy.copy(activeBatchId = 2), legacy.copy(status = "done"),
            legacy.copy(payloadJson = """{"chapterIds":[8]}"""))) {
            assertNull(selectNovelSubmission(pending, listOf(failed)) { changed })
        }
    }

    @Test fun automaticRetriesStayPendingUntilExhausted() {
        for (attempt in 0..3) {
            val failure = DownloadFailure.forAttempt(attempt)
            val retry = attempt < 3
            assertEquals(if (retry) "pending" else "failed", failure.status)
            assertEquals(retry, failure.result() is androidx.work.ListenableWorker.Result.Retry)
        }
    }

    @Test fun singlePageRetryKeepsFirstAndMiddlePagesAcrossSnapshotUpdates() {
        for (index in listOf(0, 49)) {
            val pending = DownloadQueue.withPageIndex(null, index)
            assertEquals(index, DownloadQueue.retryPageIndex(pending))
            val downloading = DownloadQueue.withPageIndex("""{"id":12,"pageCount":100}""", index)
            val failed = DownloadQueue.withPageIndex(downloading, index)
            assertEquals(index, DownloadQueue.retryPageIndex(failed))
            assertEquals(100, com.google.gson.JsonParser.parseString(failed).asJsonObject["pageCount"].asInt)
        }
    }

    @Test fun wholeWorkAndLegacyRetriesHaveNoPageIndex() {
        val snapshot = """{"pageCount":100}"""
        assertNull(DownloadQueue.retryPageIndex(null))
        assertNull(DownloadQueue.retryPageIndex(DownloadQueue.withPageIndex(snapshot, null)))
        assertNull(DownloadQueue.retryPageIndex(DownloadQueue.withPageIndex(snapshot, -1)))
        assertTrue(runCatching { DownloadQueue.retryPageIndex("""{"downloadPageIndex":-1}""") }.isFailure)
    }

    private val claims = DownloadClaimRegistry()
    private val entry = DownloadEntryEntity(12, "novel", format = "TXT", scopeKey = "series")
    private var row: DownloadEntryEntity? = null
    private var scheduled = false

    private suspend fun submit(schedule: suspend () -> Unit) = submitDownload(
        entry, claims, { false }, { row }, { row = it }, { scheduled }, schedule,
    ) == Submission.ENQUEUED

    @Test fun requeuingFromDetailOrViewerPreservesTheIllustrationDirectory() = runTest {
        val previous = DownloadEntryEntity(12, "illust", status = "done", localPath = "/files/Downloads/pixiv_12")
        for (page in listOf(null, 1)) {
            row = previous
            val pending = DownloadEntryEntity(12, "illust", payloadJson = DownloadQueue.withPageIndex(null, page))
            val result = submitDownload(pending, claims, { false }, { row }, { row = it }, { false }) {
                assertEquals(previous.localPath, row?.localPath)
                assertEquals(page, DownloadQueue.retryPageIndex(row?.payloadJson))
            }
            assertEquals(Submission.ENQUEUED, result)
        }
    }

    @Test fun completeArtifactSkipsSchedulingAndPreservesIndex() = runTest {
        val done = entry.copy(status = "done")
        val result = submitDownload(
            entry, claims, { it == done }, { done }, { error("write") }, { error("query") }, { error("submit") },
        )
        assertEquals(Submission.COMPLETE, result)
    }

    @Test fun rejectsBusyBatchAndScheduledWork() = runTest {
        row = entry.copy(activeBatchId = 2)
        assertFalse(submit { error("batch") })
        assertEquals(2L, row?.activeBatchId)
        row = null
        claims.withClaim(ArtifactKey.novel(12, "TXT", "series")) {
            assertFalse(submit { error("busy") })
        }
        scheduled = true
        assertFalse(submit { error("duplicate") })
        assertNull(row)
    }

    @Test fun failedSubmissionRestoresPreviousOrDeletesNewPending() = runTest {
        val previous = entry.copy(status = "done", localPath = "content://old")
        for (old in listOf(previous, null)) {
            row = old
            val failure = runCatching {
                submit {
                    assertEquals("pending", row?.status)
                    assertEquals(old?.localPath, row?.localPath)
                    error("enqueue")
                }
            }
            assertEquals("enqueue", failure.exceptionOrNull()?.message)
            assertEquals(old, row)
        }
        assertTrue(submit { assertEquals("pending", row?.status) })
    }

    @Test fun staleRetryCannotReplaceFinishedWork() = runTest {
        val result = submitDownload(
            entry.copy(status = "failed"), claims, { false }, { entry.copy(status = "done") },
            { error("write") }, { false }, { error("submit") },
        )
        assertEquals(Submission.BUSY, result)
    }

    private suspend fun reconcile(hasWork: suspend () -> Boolean = { scheduled }) =
        markOrphanedStandaloneDownload(
            ArtifactKey.novel(12, "TXT", "series"), claims, hasWork, { row }, { row = it },
        )

    @Test fun orphanedStandaloneRowsBecomeRetryableWithoutLosingMetadata() = runTest {
        for (status in listOf(DownloadEntryEntity.STATUS_PENDING, DownloadEntryEntity.STATUS_DOWNLOADING)) {
            val orphan = entry.copy(
                status = status,
                localPath = "content://old-published-export",
                seriesId = 9L,
                payloadJson = "{}",
                progress = 42,
            )
            row = orphan
            reconcile()
            assertEquals(orphan.copy(status = DownloadEntryEntity.STATUS_FAILED, updatedAt = row!!.updatedAt), row)
        }
    }

    @Test fun reconciliationDoesNotTouchScheduledOrClaimedWork() = runTest {
        val active = entry.copy(status = DownloadEntryEntity.STATUS_DOWNLOADING)
        row = active
        scheduled = true
        reconcile()
        assertSame(active, row)
        scheduled = false
        claims.withClaim(ArtifactKey.novel(12, "TXT", "series")) {
            reconcile()
        }
        assertSame(active, row)
    }

    @Test fun reconciliationRechecksLatestBatchAndTerminalState() = runTest {
        for (current in listOf(entry.copy(activeBatchId = 5L), entry.copy(status = DownloadEntryEntity.STATUS_DONE), null)) {
            row = current
            reconcile()
            assertSame(current, row)
        }
    }

    @Test fun failedWorkManagerLookupIsNotTreatedAsMissingWork() = runTest {
        row = entry
        val failure = runCatching { reconcile { error("work state unavailable") } }
        assertEquals("work state unavailable", failure.exceptionOrNull()?.message)
        assertSame(entry, row)
    }

    @Test fun failureCannotOverwriteNewerState() = runTest {
        val newer = entry.copy(status = "done")
        runCatching { submit { row = newer; error("late") } }
        assertSame(newer, row)
    }
}
