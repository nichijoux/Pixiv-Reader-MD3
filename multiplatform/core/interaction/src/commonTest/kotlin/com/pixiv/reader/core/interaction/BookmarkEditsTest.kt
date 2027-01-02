package com.pixiv.reader.core.interaction

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest

class BookmarkEditsTest {
    @Test fun replacementsKeepOrderAndEvictionSkipsActiveWrites() {
        val busy = BookmarkStatus(true, busy = true)
        val idle = BookmarkStatus(false)
        val initial = mapOf("novel:1" to busy, "illust:1" to idle)
        fun Map<String, BookmarkStatus>.change(key: String, status: BookmarkStatus?) =
            withBookmark(key, status, limit = 2) { !it.busy }
        assertSame(initial, initial.change("novel:2", null))
        assertSame(initial, initial.change("illust:1", idle.copy()))
        val inserted = initial.change("novel:2", idle)
        assertEquals(listOf("novel:1", "novel:2"), inserted.keys.toList())
        assertEquals(busy, inserted["novel:1"])
        assertEquals(listOf("novel:1", "illust:1"), initial.keys.toList())
        assertEquals(inserted.keys.toList(), inserted.change("novel:1", idle).keys.toList())
        assertEquals(mapOf("novel:2" to idle), inserted.change("novel:1", null))
    }

    @Test fun switchAccountOrReopenRejectsLateDetailAndPendingWrite() = runTest {
        var version = InteractionVersion(1, 1)
        val edits = BookmarkEdits({ "novel:42" }, { version })
        edits.begin(true, false)
        val gate = CompletableDeferred<Unit>()
        val load = async(start = CoroutineStart.UNDISPATCHED) {
            edits.restore { gate.await(); BookmarkDraft(true, listOf("旧")) }
        }
        edits.begin(false, false)
        edits.change { it.create("新") }
        val submit = async(start = CoroutineStart.UNDISPATCHED) { edits.save { gate.await() } }
        version = InteractionVersion(2, 1)
        edits.begin(false, true)
        edits.change { it.create("另一账号") }
        gate.complete(Unit)
        load.join()
        submit.join()
        assertTrue(load.isCancelled && submit.isCancelled)
        assertEquals(BookmarkDraft(true, listOf("另一账号")), edits.state.value.draft)
        assertFalse(edits.state.value.saving)
    }

    @Test fun cachedDetailsBelongToConfirmedChangesOnly() = runTest {
        val writes = BookmarkWrites { InteractionVersion(1, 1) }
        val details = BookmarkDraft(true, listOf("星"))
        val target = "novel:42"
        val publish: (Boolean, Boolean) -> Unit = { _, _ -> }
        writes.submit(target, true, details, { false }, publish) {}
        writes.submit(target, true, BookmarkDraft(false), { true }, publish) { error("offline") }
        assertEquals(mapOf(target to details), writes.confirmed.value)
        writes.submit(target, false, details, { true }, publish) {}
        assertTrue(writes.confirmed.value.isEmpty())
    }

    @Test fun doubleClickSubmitsOnceAndReenteredDraftSurvives() = runTest {
        val edits = BookmarkEdits({ "illust:42" }, { InteractionVersion(3, 1) })
        edits.begin(false, true)
        edits.change { it.create(" 海 ").create("海").create(" ") }
        var calls = 0
        val gate = CompletableDeferred<Unit>()
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            edits.save {
                calls++
                assertEquals(BookmarkDraft(true, listOf("海")), it)
                gate.await()
            }
        }
        assertFalse(edits.save { calls++ })
        edits.change { it.toggle("海") }
        edits.change { it.toggle("海") }
        gate.complete(Unit)
        assertFalse(first.await())
        assertEquals(1, calls)
        assertEquals(listOf("海"), edits.state.value.draft.tags)
        assertTrue(edits.save { calls++ })
        assertEquals(2, calls)
    }
}
