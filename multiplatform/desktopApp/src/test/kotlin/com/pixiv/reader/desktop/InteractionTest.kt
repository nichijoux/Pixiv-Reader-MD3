package com.pixiv.reader.desktop

import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.desktop.download.DesktopQueue
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.AppUi
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class InteractionTest {
    @get:Rule val temporary = TemporaryFolder()
    private val work = Work(42, Kind.ILLUST, "sample", Creator(66, "Studio"))

    @Test fun writeOnceRestoreFailedBookmarkAndKeepNewerDraft() = runBlocking {
        val root = temporary.root.toPath()
        val accounts = DesktopNetwork(root) {}
        val connection = accounts.connection.value
        val gate = CompletableDeferred<Unit>()
        val posts = mutableListOf<Pair<String, Long?>>()
        var bookmarks = 0
        var messages = 0
        var success = 0
        val catalog = object : Catalog by connection.catalog {
            override suspend fun bookmark(work: Work, value: Boolean, privateOnly: Boolean, tags: List<String>) {
                bookmarks++
                gate.await()
                throw IOException()
            }

            override suspend fun post(work: Work, text: String, parentId: Long?, stamp: Long?) {
                assertEquals(73L, parentId)
                posts += text to stamp
                if (posts.size == 1) throw IOException()
            }
        }
        DesktopLibrary(root, 1).use { db ->
            val queue = DesktopQueue(1, db, db, catalog, connection.books, connection.media, root) { true }
            val app = AppUi(accounts, db, catalog, queue, HostActions(db, null), {}, {}, { messages++ }, this)
            app.bookmark(work, true)
            app.bookmark(work, true)
            assertTrue(app.busy(work.key))
            assertTrue(app.shown(work).bookmarked)
            yield()
            assertEquals(1, bookmarks)
            gate.complete(Unit)
            yield()
            assertFalse(app.shown(work).bookmarked)
            assertFalse(app.busy(work.key))
            assertEquals(1, messages)

            val key = "comment:${work.key}:73"
            val draft = "@Studio (star) hello"
            app.editDraft(key, draft)
            repeat(2) { app.postComment(work, 73, null) { success++ } }
            yield()
            assertEquals(draft, app.draft(key))
            assertEquals(1, posts.size)
            assertEquals(0, success)
            app.postComment(work, 73, 101) { success++ }
            yield()
            assertEquals("" to 101L, posts.last())
            assertEquals(draft, app.draft(key))
            app.postComment(work, 73, null) { success++ }
            app.editDraft(key, "new")
            yield()
            assertEquals("new", app.draft(key))
            assertEquals(2, success)
            app.postComment(work, 73, null) { success++ }
            yield()
            assertEquals("", app.draft(key))
            assertEquals(3, success)
            queue.stop()
        }
        connection.close()
    }
}
