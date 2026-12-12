package com.pixiv.reader.core.network.download

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class DownloadAccountGuardTest {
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
