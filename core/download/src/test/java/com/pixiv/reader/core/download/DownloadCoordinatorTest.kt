package com.pixiv.reader.core.download

import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class DownloadCoordinatorTest {
    private val claims = DownloadClaimRegistry()
    private val entry = DownloadEntryEntity(12, "novel", format = "TXT", scopeKey = "series")
    private var row: DownloadEntryEntity? = null
    private var scheduled = false

    private suspend fun submit(schedule: suspend () -> Unit) = submitDownload(
        entry, claims, { false }, { row }, { row = it }, { scheduled }, schedule,
    ) == Submission.ENQUEUED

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

    @Test fun failureCannotOverwriteNewerState() = runTest {
        val newer = entry.copy(status = "done")
        runCatching { submit { row = newer; error("late") } }
        assertSame(newer, row)
    }
}
