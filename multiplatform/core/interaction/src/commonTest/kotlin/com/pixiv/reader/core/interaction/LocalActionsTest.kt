package com.pixiv.reader.core.interaction

import kotlin.test.assertFailsWith
import kotlinx.coroutines.CancellationException
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.config.LocalFilters
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest

class LocalActionsTest {
    @Test fun workEligibilityAndShareNeverTreatLocalFileOrUnknownTypeAsArtwork() {
        assertNull(WorkActions.forWork("document", 9, localOnly = true))
        assertNull(WorkActions.forWork("novel", 0, localOnly = true))
        val saved = requireNotNull(WorkActions.forWork("illust", 7, localOnly = true))
        assertFalse(saved.canDownload || saved.canBookmark)
        assertEquals("https://www.pixiv.net/artworks/7", saved.share(null))
        val book = requireNotNull(WorkActions.forWork("novel", 7, localOnly = false))
        assertTrue(book.canBookmark)
        assertFalse(book.canDownload)
        assertEquals("海\nhttps://www.pixiv.net/novel/show.php?id=7", book.share("海"))
        assertTrue(requireNotNull(WorkActions.forWork("illust", 7, false)).canDownload)
        assertFalse(requireNotNull(WorkActions.forWork("illust", 7, false, false)).canBookmark)
    }

    @Test fun localUndoPreservesOtherRulesAndOldUndoCannotOverwriteNewChoices() = runTest {
        var version = InteractionVersion(1, 1)
        var filters = LocalFilters(users = mapOf(4L to "A|B"), tags = listOf("Blue"))
        val local = LocalActions({ version }) { change -> filters = change(filters) }
        val tag = requireNotNull(local.filter(FilterTarget.Tag(" blue "), false))
        assertTrue(filters.tags.isEmpty())
        local.filter(FilterTarget.Tag("新"), true)
        tag.undo()
        assertEquals(listOf("Blue", "新"), filters.tags)
        val author = FilterTarget.Author(4)
        val old = requireNotNull(local.filter(author, false))
        local.filter(FilterTarget.Author(4, "后来"), true)
        local.filter(author, false)
        old.undo()
        assertTrue(filters.users.isEmpty())
        val cleared = requireNotNull(local.filter(FilterTarget.AllTags, false))
        local.filter(FilterTarget.Tag("追加"), true)
        cleared.undo()
        assertEquals(listOf("Blue", "新", "追加"), filters.tags)
        val item = FilterTarget.Work("illust:4")
        val first = requireNotNull(local.filter(item, true))
        local.refreshFilters()
        first.undo()
        assertEquals(setOf("illust:4"), filters.works)
        val second = requireNotNull(local.filter(item, false))
        version = InteractionVersion(2, 1)
        second.undo()
        assertTrue(filters.works.isEmpty())
    }

    @Test fun clearingArtInvalidatesOnlyItsMenuUndoAndNeverRestoresIntoAnotherSession() = runTest {
        var version = InteractionVersion(1, 1)
        val actions = LocalActions({ version }) { error("No preference change") }
        val restored = mutableListOf<String>()
        fun receipt(name: String) = LocalResult { restored += name }
        val book = requireNotNull(actions.change("later:novel:1") { receipt("book") })
        val art = requireNotNull(actions.change("later:illust:1") { receipt("art") })
        val clear = requireNotNull(actions.clearStored("illust", true) { receipt("clear") })
        art.undo()
        book.undo()
        book.undo()
        version = InteractionVersion(2, 1)
        clear.undo()
        assertEquals(listOf("book"), restored)
    }

    @Test fun onlySuccessfulImportInvalidatesUndoForReplacedData() = runTest {
        val local = LocalActions({ InteractionVersion(1, 1) }) { error("No preference change") }
        var restored = 0
        suspend fun remove() = requireNotNull(local.clearStored("illust", false) { LocalResult { restored++ } })
        val first = remove()
        assertFailsWith<IllegalStateException> { local.restoreBackup { error("rollback") } }
        first.undo()
        assertEquals(1, restored)
        val second = remove()
        local.restoreBackup { Unit }
        second.undo()
        assertEquals(1, restored)
    }

    @Test fun olderReadAndLocalFailureCannotPublishAfterOwnershipChanges() = runTest {
        var version = InteractionVersion(1, 1)
        val web = RemoteBlocks { version }
        assertFailsWith<CancellationException> {
            web.load(2) {
                version = version.copy(connection = 2)
                error("old web failure")
            }
        }
        assertTrue(web.states.value.isEmpty())
        val local = LocalActions({ version }) { error("No preference change") }
        assertFailsWith<CancellationException> {
            local.change("later:novel:2") {
                version = InteractionVersion(2, 2)
                error("old store failure")
            }
        }
        val result = requireNotNull(local.change("later:novel:2") {
            LocalResult {
                version = InteractionVersion(3, 3)
                error("late undo failure")
            }
        })
        assertFailsWith<CancellationException> { result.undo() }
    }

    @Test fun remoteFailureDoesNotEditLocalAndWebSessionChangeInvalidatesOldResult() = runTest {
        var version = InteractionVersion(3, 1)
        val remote = RemoteBlocks { version }
        val gate = CompletableDeferred<Unit>()
        remote.load(5) { false }
        assertTrue(remote.change(5, true) { error("server") }.isFailure)
        assertEquals(ToggleUiState.OFF, remote.states.value[5])
        val old = async(start = CoroutineStart.UNDISPATCHED) {
            remote.change(5, true) { gate.await() }
        }
        version = InteractionVersion(3, 2)
        remote.load(5) { false }
        gate.complete(Unit)
        old.join()
        assertTrue(old.isCancelled)
        assertEquals(ToggleUiState.OFF, remote.states.value[5])
    }
}
