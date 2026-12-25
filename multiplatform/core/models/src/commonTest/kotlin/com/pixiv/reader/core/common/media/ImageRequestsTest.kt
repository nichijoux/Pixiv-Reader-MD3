package com.pixiv.reader.core.common.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

class ImageRequestsTest {
    @Test fun staticMasterAndSignedAddressesHaveDifferentStorageRights() {
        val url = "https://i.pximg.net/c/540x540_70/img-master/img/p0_master1200.jpg"
        assertEquals(ImageCache.PREVIEW, imageCache(url))
        assertEquals(ImageCache.PREVIEW, imageCache("https://i.pximg.net/user-profile/1.png"))
        assertEquals(ImageCache.STATIC, imageCache("https://i.pximg.net/img-original/1.webp"))
        for (other in listOf("$url?signature=sample", "$url#token", url.replace("/img/", "//"),
            url.replace("/img/", "/../"), url.replace("https", "http"), url.replace("i.", "user@i."),
            url.replace(".net/", ".net:444/"), "https://downloads.fanbox.cc/1.png", "file:///1.jpg")) {
            assertEquals(ImageCache.NONE, imageCache(other))
        }
    }

    @Test fun clearWaitsForTheOldWriterAndBlocksNewReadsUntilReset() = runTest {
        val requests = ImageRequests()
        val events = mutableListOf<String>()
        val clearing = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val old = async(start = CoroutineStart.UNDISPATCHED) {
            requests.load({ 1 }) { check ->
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { events.add("released") }
                    check()
                    events.add("stale")
                }
            }
        }
        val clear = async {
            requests.clear {
                events.add("clear")
                clearing.complete(Unit)
                resume.await()
                events.add("reset")
            }
        }
        clearing.await()
        val fresh = async(start = CoroutineStart.UNDISPATCHED) {
            requests.load({ 1 }) { events.add("fresh") }
        }
        assertTrue(!fresh.isCompleted)
        resume.complete(Unit)
        clear.await()
        fresh.await()
        assertTrue(old.isCancelled)
        assertEquals(listOf("released", "clear", "reset", "fresh"), events)
    }

    @Test fun memoryHitDoesNotStartALoadAndAMissCannotAdoptANewSession() = runTest {
        val requests = ImageRequests()
        var owner = 1
        val initial = requests.load({ owner }, cached = { 7 }) { error("Already decoded") }
        assertEquals(7, initial)
        assertFailsWith<CancellationException> {
            requests.load({ owner }, cached = { owner = 2; 8 }) { error("Stale hit") }
        }
        assertFailsWith<CancellationException> {
            requests.load<Int>({ owner }, cached = { owner = 3; null }) { error("Stale miss") }
        }
        assertEquals(9, requests.load({ owner }, cached = { null }) { 9 })
    }

    @Test fun sessionAndConnectionChangesDiscardLateResults() = runTest {
        val requests = ImageRequests()
        var version: Any? = 1
        assertFailsWith<CancellationException> { requests.load({ version }) { version = 2 } }
        assertFailsWith<CancellationException> { requests.load({ version }) { version = null } }
        assertFailsWith<CancellationException> { requests.load({ version }) { error("closed") } }
        assertEquals(17, requests.load({ 3 }) { 17 })
    }
}
