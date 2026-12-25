package com.pixiv.reader.core.download

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class DownloadAccountGuardTest {
    @Test fun invalidOwnerTagsAndSameUidReloginDoNotAdoptTheOldTask() = runTest {
        assertEquals(0L, DownloadQueue.owner(setOf("pixiv_owner:broken")))
        assertEquals(0L, DownloadQueue.owner(setOf("pixiv_owner:1", "pixiv_owner:2")))
        assertNull(DownloadQueue.owner(setOf("legacy")))
        var sameLogin = true
        var published = false
        val result = whileAccountActive(MutableStateFlow(7L), 7, { sameLogin }) {
            sameLogin = false
            ensureDownloadActive()
            published = true
        }
        assertNull(result)
        assertFalse(published)
    }

    @Test
    fun switchStopsOldJobWithoutCancellingNewJob() = runTest {
        val uid = MutableStateFlow(7L)
        val started = CompletableDeferred<Unit>()
        val old = async {
            whileAccountActive<Unit>(uid, 7L) {
                started.complete(Unit)
                awaitCancellation()
            }
        }
        started.await()
        uid.value = 9L
        assertNull(old.await())
        assertNull(whileAccountActive<Unit>(uid, 7L) { error("wrong owner") })
        assertEquals("ok", whileAccountActive(uid, 9L) { "ok" })
        assertEquals(7L, DownloadQueue.owner(setOf("other", DownloadQueue.ownerTag(7L))))
    }
}
