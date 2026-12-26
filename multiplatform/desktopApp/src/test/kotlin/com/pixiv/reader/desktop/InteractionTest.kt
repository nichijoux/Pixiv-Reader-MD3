package com.pixiv.reader.desktop

import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.interaction.FilterTarget
import com.pixiv.reader.core.common.ToggleUiState
import kotlinx.coroutines.flow.MutableStateFlow
import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.desktop.download.DesktopQueue
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.AppUi
import com.pixiv.reader.shared.design.AppNotice
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.core.common.MessageType
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class InteractionTest {
    @get:Rule val temporary = TemporaryFolder()
    private val work = Work(42, Kind.ILLUST, "sample", Creator(66, "Studio"))

    private fun AppUi.addBookmark(draft: BookmarkDraft) =
        relations.launchBookmark(controls.scope, shown(work), true, draft, { failure(it) })

    private suspend fun CoroutineScope.withApp(
        catalog: (Catalog) -> Catalog,
        notify: (AppNotice) -> Unit = {},
        verify: suspend (AppUi, MutableStateFlow<SessionState>, DesktopLibrary) -> Unit,
    ) {
        val root = temporary.root.toPath()
        val network = DesktopNetwork(root) { error("Unexpected browser") }
        val session = MutableStateFlow(SessionState(Identity(1, "A"), generation = 1))
        val accounts = object : Accounts by network { override val state = session }
        network.connection.value.use { connection ->
            val fake = catalog(connection.catalog)
            DesktopLibrary(root, 1).use { db ->
                val queue = DesktopQueue(1, db, db, fake, connection.books, connection.media, root) { true }
                try {
                    val app = AppUi(accounts, db, fake, queue, HostActions(db, null), {}, {}, notify, this)
                    verify(app, session, db)
                } finally {
                    queue.stop()
                }
            }
        }
    }

    @Test fun resourceOnlyNoticesHaveTheSameMeaningAfterLanguageChanges() = runBlocking {
        val events = mutableListOf<AppNotice>()
        withApp({ it }, { events += it }) { app, _, _ ->
            app.message(Res.string.desktop_manual)
            app.message(Res.string.desktop_failed)
            app.message(Res.string.desktop_queue_added)
            assertEquals(listOf(MessageType.INFO, MessageType.ERROR, MessageType.SUCCESS), events.map { it.type })
        }
    }

    @Test fun onlyTheFailureIsReportedWithoutReplayingTheAction() = runBlocking {
        val events = mutableListOf<AppNotice>()
        var attempts = 0
        withApp({ it }, { events += it }) { app, _, _ ->
            app.runTask {
                attempts++
                throw IOException("HTTP 429")
            }.join()
        }
        assertEquals(1, attempts)
        assertEquals(MessageType.ERROR, events.single().type)
    }

    @Test fun cancelledTaskAndLateFailureDoNotShowAnErrorForTheNextLogin() = runBlocking {
        var count = 0
        withApp({ it }, { count++ }) { app, session, _ ->
            app.runTask { throw IOException("interrupted", CancellationException("cancelled")) }.join()
            app.runTask {
                session.value = session.value.copy(generation = 2)
                throw IOException("obsolete")
            }.join()
            assertEquals(0, count)
        }
    }

    @Test fun sameCreatorAcrossPagesAndIndependentWatchlistsRejectLateAccountResult() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        withApp({ delegate ->
            object : Catalog by delegate {
                override suspend fun follow(id: Long, value: Boolean, privateOnly: Boolean) {
                    calls += "follow:$id:$value:$privateOnly"
                    gate.await()
                }
                override suspend fun watch(seriesId: Long, novel: Boolean, add: Boolean) {
                    calls += "watch:$seriesId:$novel:$add"
                    if (novel) throw IOException()
                }
            }
        }) { app, session, _ ->
            repeat(2) { app.controls.follow(work.creator, privateOnly = true) }
            assertTrue(app.shown(work.copy(id = 17, kind = Kind.NOVEL)).creator.followed)
            assertTrue(app.busy("follow:66"))
            app.controls.watch(66, novel = true, enabled = true)
            app.controls.watch(66, novel = false, enabled = true)
            assertEquals(ToggleUiState.OFF, app.relations.watchStates(true).value[66L])
            assertEquals(ToggleUiState.ON, app.relations.watchStates(false).value[66L])
            session.value = SessionState(Identity(2, "B"), generation = 2)
            gate.complete(Unit)
            yield()
            app.controls.follow(work.creator)
            app.controls.watch(66, novel = true, enabled = true)
            assertFalse(app.shown(work).creator.followed)
            assertFalse(app.busy("follow:66"))
            assertEquals(listOf("follow:66:true:true", "watch:66:true:true", "watch:66:false:true"), calls)
        }
    }

    @Test fun storedBookmarkReadDoesNotOverwritePrivateTagsOrWriteWhenAlreadyAdded() = runBlocking {
        var lookups = 0
        var calls = 0
        withApp({ delegate ->
            object : Catalog by delegate {
                override suspend fun bookmarkDetails(work: Work): BookmarkDetails {
                    lookups++
                    return BookmarkDetails(true, listOf("原标签"), bookmarked = true)
                }
                override suspend fun bookmark(work: Work, value: Boolean, privateOnly: Boolean, tags: List<String>) {
                    calls++
                }
            }
        }) { app, _, _ ->
            app.bookmarkStored(work, false)
            assertEquals(1, lookups)
            assertEquals(0, calls)
            assertTrue(app.shown(work).let { it.bookmarked && app.relations.marks.value[it.blockKey]?.privateOnly == true })
        }
    }

    @Test fun blockAndReadLaterUndoUseOriginalRecordAndCannotOverrideNewEdits() = runBlocking {
        withApp({ it }) { app, _, db ->
            app.localActions.filter(FilterTarget.Author(66, "原作者"), true)
            val removed = requireNotNull(app.localActions.filter(FilterTarget.Author(66), false))
            app.localActions.filter(FilterTarget.Tag("Blue"), true)
            removed.undo()
            assertEquals("原作者", db.preferences.value.blockedNames[66])
            assertEquals(listOf("Blue"), db.preferences.value.mutedTags)
            app.remoteBlocks.load(66) { false }
            assertTrue(app.remoteBlocks.change(66, true) { throw IOException() }.isFailure)
            assertEquals(listOf(66L), db.preferences.value.blockedUsers)
            val saved = work.copy(title = "原始快照", width = 600, height = 999)
            db.remember(saved, later = true)
            val deletion = requireNotNull(app.changeLater(work, false))
            deletion.undo()
            assertEquals(saved, db.list(Query(Feed.LATER), null).items.single())
            val previous = requireNotNull(app.changeLater(work, false))
            val newest = work.copy(title = "后来添加")
            db.remember(newest, later = true)
            previous.undo()
            assertEquals(newest, db.list(Query(Feed.LATER), null).items.single())
            app.changeLater(work, false)
            val added = requireNotNull(app.changeLater(work, true))
            db.remember(newest, later = true)
            added.undo()
            assertEquals(newest, db.list(Query(Feed.LATER), null).items.single())
        }
    }

    @Test fun retypingTheSameReplyWhilePostingDoesNotConsumeTheNewVersion() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        withApp({ delegate ->
            object : Catalog by delegate {
                override suspend fun post(work: Work, text: String, parentId: Long?, stamp: Long?) {
                    assertEquals(73L, parentId)
                    calls += text
                    gate.await()
                }
            }
        }) { app, _, _ ->
            val key = "comment:${work.key}:73"
            val text = "@Studio (star) 晚安"
            app.comments.drafts.edit(key, text)
            repeat(2) { app.comments.post(work, 73, null) {} }
            yield()
            app.comments.drafts.edit(key, "")
            app.comments.drafts.edit(key, text)
            gate.complete(Unit)
            yield()
            assertEquals(listOf(text), calls)
            assertEquals(text, app.comments.drafts.read(key))
        }
    }

    @Test fun repeatedIllustrationWriteSharesOneRequestAcrossPages() = runBlocking {
        val root = temporary.root.toPath()
        val accounts = DesktopNetwork(root) {}
        val gate = CompletableDeferred<Unit>()
        val requests = mutableListOf<Triple<Long, String, List<String>>>()
        accounts.connection.value.use { connection ->
            val fake = object : Catalog by connection.catalog {
                override suspend fun bookmark(work: Work, value: Boolean, privateOnly: Boolean, tags: List<String>) {
                    requests += Triple(work.id, if (privateOnly) "private" else "public", tags)
                    gate.await()
                }
            }
            DesktopLibrary(root, 1).use { db ->
                val queue = DesktopQueue(1, db, db, fake, connection.books, connection.media, root) { true }
                try {
                    val app = AppUi(accounts, db, fake, queue, HostActions(db, null), {}, {}, {}, this)
                    repeat(2) { app.addBookmark(BookmarkDraft(true, listOf("海"))) }
                    assertTrue(app.shown(work.copy(title = "详情")).bookmarked)
                    assertTrue(app.relations.busy(work.copy(kind = Kind.MANGA)))
                    assertFalse(app.shown(work.copy(kind = Kind.NOVEL)).bookmarked)
                    assertFalse(app.shown(work.copy(id = 43)).bookmarked)
                    gate.complete(Unit)
                    yield()
                    assertTrue(app.shown(work).let { it.bookmarked && app.relations.marks.value[it.blockKey]?.privateOnly == true })
                    app.update(work.copy(title = "迟到的详情"))
                    assertEquals("迟到的详情", app.shown(work).title)
                    assertTrue(app.shown(work).bookmarked)
                    assertTrue(app.shown(work.copy(notificationId = 3L)).let { it.bookmarked && app.relations.marks.value[it.blockKey]?.privateOnly == true })
                    assertEquals(listOf(Triple(42L, "private", listOf("海"))), requests)
                } finally {
                    gate.complete(Unit)
                    queue.stop()
                }
            }
        }
    }

    @Test fun lateWritesDoNotClearDraftConfirmBookmarkOrReplay() = runBlocking {
        val root = temporary.root.toPath()
        val network = DesktopNetwork(root) { error("Unexpected browser") }
        val initial = network.connection.value
        val gate = CompletableDeferred<Unit>()
        var posts = 0
        var bookmarks = 0
        var success = 0
        val fake = object : Catalog by initial.catalog {
            override suspend fun bookmark(work: Work, value: Boolean, privateOnly: Boolean, tags: List<String>) {
                bookmarks++
                gate.await()
            }

            override suspend fun post(work: Work, text: String, parentId: Long?, stamp: Long?) {
                posts++
                gate.await()
            }
        }
        DesktopLibrary(root, 1).use { db ->
            val queue = DesktopQueue(1, db, db, fake, initial.books, initial.media, root) { true }
            try {
                val app = AppUi(network, db, fake, queue, HostActions(db, null), {}, {}, {}, this)
                val key = "comment:${work.key}:0"
                app.comments.drafts.edit(key, "draft")
                app.comments.post(work, 0, null) { success++ }
                app.addBookmark(BookmarkDraft(privateOnly = true))
                yield()
                assertEquals(1, posts)
                assertEquals(1, bookmarks)
                network.applyNetwork(Preferences(mirror = "a.example.org"))
                network.applyNetwork(Preferences())
                app.comments.post(work, 0, null) { success++ }
                app.addBookmark(BookmarkDraft(false))
                gate.complete(Unit)
                yield()
                assertEquals("draft", app.comments.drafts.read(key))
                assertEquals(0, success)
                assertFalse(app.shown(work).bookmarked)
                assertFalse(app.busy(key) || app.busy(work.key))
                assertEquals(1, posts)
                assertEquals(1, bookmarks)
                app.comments.post(work, 0, null) { success++ }
                app.addBookmark(BookmarkDraft(false))
                yield()
                assertEquals("", app.comments.drafts.read(key))
                assertEquals(1, success)
                assertTrue(app.shown(work).bookmarked)
                assertEquals(2, posts)
                assertEquals(2, bookmarks)
            } finally {
                gate.complete(Unit)
                queue.stop()
                network.connection.value.close()
            }
        }
    }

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
            app.addBookmark(BookmarkDraft(false))
            app.addBookmark(BookmarkDraft(false))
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
            app.comments.drafts.edit(key, draft)
            repeat(2) { app.comments.post(work, 73, null) { success++ } }
            yield()
            assertEquals(draft, app.comments.drafts.read(key))
            assertEquals(1, posts.size)
            assertEquals(0, success)
            app.comments.post(work, 73, 101) { success++ }
            yield()
            assertEquals("" to 101L, posts.last())
            assertEquals(draft, app.comments.drafts.read(key))
            app.comments.post(work, 73, null) { success++ }
            app.comments.drafts.edit(key, "new")
            yield()
            assertEquals("new", app.comments.drafts.read(key))
            assertEquals(2, success)
            app.comments.post(work, 73, null) { success++ }
            yield()
            assertEquals("", app.comments.drafts.read(key))
            assertEquals(3, success)
            queue.stop()
        }
        connection.close()
    }
}
