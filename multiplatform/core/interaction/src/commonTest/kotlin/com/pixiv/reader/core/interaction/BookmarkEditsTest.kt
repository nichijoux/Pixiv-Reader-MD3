package com.pixiv.reader.core.interaction

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest

class BookmarkEditsTest {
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
