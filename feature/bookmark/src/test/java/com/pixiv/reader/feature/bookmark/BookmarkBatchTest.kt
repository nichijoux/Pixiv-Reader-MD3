package com.pixiv.reader.feature.bookmark

import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.interaction.BatchOperation
import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.interaction.BookmarkStatus
import com.pixiv.reader.core.interaction.InteractionVersion
import com.pixiv.reader.core.interaction.SelectionBatch
import com.pixiv.reader.core.interaction.WorkBatch
import com.pixiv.reader.core.interaction.WorkRelations
import com.pixiv.reader.shared.BrowseCatalog
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.Page
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.RelationSource
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.bookmarkWork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class BookmarkBatchTest {
    private val rows = (1L..4L).map { bookmarkWork(it, novel = false).copy(bookmarked = true) }
    private val filter = BookmarkQuery(BookmarkType.ILLUST)
    private var write: suspend (Work, Boolean, Boolean) -> Unit = { _, _, _ -> }
    private val source = object : BrowseCatalog<Work>, RelationSource {
        override suspend fun fetch(query: Query, cursor: String?) = Page(rows)
        override suspend fun bookmark(work: Work, value: Boolean, privateOnly: Boolean, tags: List<String>) =
            write(work, value, privateOnly)
        override suspend fun bookmarkDetails(work: Work) = error("unused")
        override suspend fun follow(id: Long, value: Boolean, privateOnly: Boolean) = error("unused")
        override suspend fun watch(seriesId: Long, novel: Boolean, add: Boolean) = error("unused")
        override suspend fun articles(cursor: String?) = error("unused")
        override suspend fun notifications(group: Long?, cursor: String?) = error("unused")
        override suspend fun watchlist(novels: Boolean, cursor: String?) = error("unused")
        override suspend fun trending() = error("unused")
        override suspend fun suggestions(word: String) = error("unused")
        override suspend fun searchOptions() = error("unused")
        override suspend fun bookmarkTags(novel: Boolean, privateOnly: Boolean) = error("unused")
    }
    private val relations = WorkRelations({ InteractionVersion(1, 1) }, source)
    private val collection = BookmarkCollection(filter, Query(Feed.BOOKMARKS), source, relations)

    @Test fun snapshotsRemainReadableAfterEditingAndClearingAHugeSession() {
        val expected = mutableMapOf<String, BookmarkStatus>()
        for (id in 1L..512L) for (novel in listOf(false, true)) {
            val item = bookmarkWork(id, novel)
            relations.initial(item, novel)
            expected[item.blockKey] = BookmarkStatus(novel)
        }
        val old = relations.marks.value
        val image = bookmarkWork(100L, false)
        val book = bookmarkWork(100L, true)
        relations.initial(image, true)
        assertEquals(true, relations.known(image))
        assertEquals(true, relations.known(book))
        assertEquals(false, old[image.blockKey]?.enabled)
        assertEquals(expected.size, relations.marks.value.size)
        assertEquals(expected.keys, relations.marks.value.keys)
        relations.clear()
        assertEquals(emptyMap<String, BookmarkStatus>(), relations.marks.value)
        assertEquals(expected, old)
        assertEquals(old, expected)
        assertEquals(expected.hashCode(), old.hashCode())
    }

    @Test fun cappedOverridesKeepTheirEstablishedEvictionOrder() {
        val small = WorkRelations({ InteractionVersion(1, 1) }, source, limit = 2)
        rows.take(2).forEach { small.initial(it, true) }
        small.initial(rows.first(), false)
        small.initial(rows.last(), true)
        assertEquals(listOf(rows[1].blockKey, rows.last().blockKey), small.marks.value.keys.toList())
    }

    @Test fun adjacentTabNeverShowsPrivateOrTaggedRowsForAnotherFilter() {
        val novel = BookmarkQuery(BookmarkType.NOVEL)
        for (saved in listOf(novel.copy(restrict = BookmarkRestrict.PRIVATE), novel.copy(tag = "星"))) {
            collection.select(saved)
            val source = collection.page(saved)
            val item = bookmarkWork(1, novel = true)
            source.restoreSnapshot(PageBatch(listOf(item), "saved"))
            collection.select(filter)
            val publicPreview = collection.page(novel)
            assertEquals(emptyList<Work>(), publicPreview.items.value)
            assertEquals(null, publicPreview.state.value.cursor)
            assertSame(source, collection.page(saved))
            collection.select(saved)
            assertEquals(listOf(item), collection.page(saved).items.value)
            assertEquals("saved", source.state.value.cursor)
            collection.select(novel)
            assertEquals(emptyList<Work>(), collection.page(novel).items.value)
        }
    }

    @Test fun undoRestoresTheConfirmedTagsAndNeverPublishesAPrivateEdit() = runTest {
        collection.load(this, filter)
        val row = rows.first()
        val approved = BookmarkDraft(true, listOf("星空", "夜景"))
        relations.save(row, true, approved).getOrThrow()
        lateinit var undo: () -> Unit
        collection.toggle(this, row, false, { undo = it }, { throw it })
        undo()
        yield()
        assertEquals(approved, relations.bookmarks.confirmed.value[row.blockKey])
        assertEquals(true, relations.marks.value[row.blockKey]?.privateOnly)
        assertEquals(rows.drop(1), collection.page(filter).items.value)
    }

    @Test fun staleUndoCannotReplaceANewerPrivateBookmark() = runTest {
        val calls = mutableListOf<Pair<Boolean, Boolean>>()
        write = { _, value, privateOnly -> calls += value to privateOnly }
        collection.load(this, filter)
        lateinit var undo: () -> Unit
        val row = rows.first()
        collection.toggle(this, row, false, { undo = it }, { throw it })
        relations.save(row, true, BookmarkDraft(true)).getOrThrow()
        undo()
        yield()
        assertEquals(listOf(false to false, true to true), calls)
        assertEquals(true, relations.marks.value[row.blockKey]?.privateOnly)
    }

    @Test fun undoRestoresOnceAndUnrelatedWritesDoNotInvalidateIt() = runTest {
        val calls = mutableListOf<Pair<Long, Boolean>>()
        write = { row, value, _ -> calls += row.id to value }
        collection.load(this, filter)
        lateinit var undo: () -> Unit
        collection.toggle(this, rows.first(), false, { undo = it }, { throw it })
        assertEquals(rows.drop(1), collection.page(filter).items.value)
        relations.save(rows[1], true, BookmarkDraft(true)).getOrThrow()
        undo()
        undo()
        yield()
        assertEquals(listOf(1L to false, 2L to true, 1L to true), calls)
        assertEquals(rows, collection.page(filter).items.value)
    }

    @Test fun cancellingAfterPartialSuccessKeepsFailuresAndUnfinishedItems() = runTest {
        val pending = CompletableDeferred<Unit>()
        write = { row, _, _ ->
            when (row.id) {
                2L -> error("offline")
                3L -> {
                    pending.complete(Unit)
                    awaitCancellation()
                }
            }
        }
        val work = WorkBatch(this, relations::interactionVersion)
        var remaining = emptySet<Long>()
        collection.load(this, filter)
        collection.submit(this, work, BatchOperation.REMOVE, setOf(1L, 2L, 3L, 4L), BookmarkDraft(false),
            download = null, remaining = { remaining = it }, report = { fail("取消不应报告全部完成") })
        pending.await()
        work.cancel()
        yield()
        assertEquals(setOf(2L, 3L, 4L), remaining)
        assertEquals(rows.drop(1), collection.page(filter).items.value)
        assertEquals(1, collection.revision.value)
    }

    private fun batch(ids: Set<Long>, operation: BatchOperation) =
        SelectionBatch(ids, operation) { InteractionVersion(1, 1) }

    @Test
    fun `批量取消只传 false 并统计部分成功`() = runTest {
        val calls = mutableListOf<Pair<Long, Boolean>>()
        val result = batch(linkedSetOf(1L, 2L, 3L), BatchOperation.REMOVE).run({ true }) { id, target ->
            calls += id to requireNotNull(target)
            if (id == 2L) Result.failure<Unit>(IllegalStateException("failed")).getOrThrow()
        }

        assertEquals(listOf(1L to false, 2L to false, 3L to false), calls)
        assertEquals(2, result.succeeded.size)
        assertEquals(setOf(2L), result.failed)
    }

    @Test
    fun `全部失败返回零且空选择不调用动作`() = runTest {
        val failed = batch(setOf(1L, 2L), BatchOperation.REMOVE).run({ true }) { _, _ ->
            Result.failure<Unit>(IllegalStateException("failed")).getOrThrow()
        }
        assertEquals(0, failed.succeeded.size)
        assertEquals(setOf(1L, 2L), failed.failed)
        val empty = batch(emptySet(), BatchOperation.REMOVE).run({ true }) { _, _ -> error("unexpected call") }
        assertEquals(0, empty.succeeded.size)
    }

    @Test
    fun `协程取消立即中止后续批量动作`() = runTest {
        val calls = mutableListOf<Long>()
        val cancellation = CancellationException("cancelled")
        try {
            batch(linkedSetOf(1L, 2L), BatchOperation.REMOVE).run({ true }) { id, _ ->
                calls += id
                throw cancellation
            }
            fail("应传播取消")
        } catch (e: CancellationException) {
            assertSame(cancellation, e)
        }
        assertEquals(listOf(1L), calls)
    }

    @Test
    fun `批量编辑容忍单项失败并统计成功数`() = runTest {
        val calls = mutableListOf<Long>()
        val result = batch(linkedSetOf(10L, 20L, 30L), BatchOperation.EDIT).run({ true }) { id, target ->
            assertEquals(true, target)
            calls += id
            if (id == 20L) throw IllegalStateException("network error")
        }

        assertEquals(listOf(10L, 20L, 30L), calls)
        assertEquals(2, result.succeeded.size)
        assertEquals(setOf(20L), result.failed)
    }

    @Test
    fun `批量编辑遇到协程取消立即传播`() = runTest {
        val calls = mutableListOf<Long>()
        val cancellation = CancellationException("cancelled")
        try {
            batch(linkedSetOf(10L, 20L), BatchOperation.EDIT).run({ true }) { id, _ ->
                calls += id
                throw cancellation
            }
            fail("应传播取消")
        } catch (e: CancellationException) {
            assertSame(cancellation, e)
        }
        assertEquals(listOf(10L), calls)
    }
}
