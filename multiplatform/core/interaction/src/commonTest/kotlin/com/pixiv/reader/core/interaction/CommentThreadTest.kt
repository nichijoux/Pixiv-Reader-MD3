package com.pixiv.reader.core.interaction

import com.pixiv.reader.core.comment.state.CommentData
import com.pixiv.reader.core.comment.state.CommentSortOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class CommentThreadTest {
    private data class Row(val id: Long, val uid: Long, val text: String, val date: String = "2026")

    private object Fields : CommentData<Row> {
        override val Row.commentId get() = id
        override val Row.authorId get() = uid
        override val Row.authorName get() = "作者$uid"
        override val Row.postedAt get() = date
        override val Row.bodyText get() = text
    }

    @Test fun filtersAndSortAreLocalAndOnlyTheFailedParentIsRetried() = runTest {
        val thread = CommentThread(backgroundScope, Fields) { InteractionVersion(1, 1) }
        backgroundScope.launch { thread.content.collect() }
        thread.filter(7, setOf(9L), true, listOf("测试词"))
        val calls = mutableListOf<Long?>()
        thread.reload { _, parent ->
            calls += parent
            when (parent) {
                null -> CommentSlice(listOf(
                    Row(1, 7, "https://example.invalid", "2024"),
                    Row(2, 8, "测试词", "2025"),
                    Row(3, 9, "屏蔽"),
                    Row(4, 8, "你好", "2026"),
                ))
                1L -> {
                    if (calls.count { it == 1L } == 1) error("offline")
                    CommentSlice(listOf(Row(11, 7, "测试词"), Row(12, 8, "测试词"), Row(13, 9, "屏蔽")))
                }
                else -> CommentSlice(listOf(Row(41, 8, "回复")))
            }
        }
        thread.loadReplies(1)
        thread.loadReplies(4)
        thread.loadReplies(1)
        runCurrent()
        assertEquals(setOf(1L), thread.repliesFailed.value)
        assertEquals(listOf(4L, 1L), thread.content.value.items.map { it.id })
        assertEquals(1, thread.content.value.hidden)
        thread.retryReplies(1)
        thread.toggleReplies(1)
        thread.toggleSort()
        runCurrent()
        val rows = thread.content.value
        assertEquals(2, rows.hidden)
        assertEquals(listOf(1L, 4L), rows.items.map { it.id })
        assertEquals(listOf(11L), rows.replies[1L]?.map { it.id })
        assertEquals(listOf(41L), rows.replies[4L]?.map { it.id })
        thread.toggleShowFiltered()
        runCurrent()
        assertEquals(listOf(1L, 2L, 4L), thread.content.value.items.map { it.id })
        assertEquals(listOf(11L, 12L), thread.content.value.replies[1L]?.map { it.id })
        assertEquals(listOf(null, 1L, 4L, 1L), calls)
        thread.clear()
        runCurrent()
        assertTrue(thread.expandedReplies.value.isEmpty())
        assertTrue(thread.content.value.items.isEmpty())
        assertTrue(thread.content.value.replies.isEmpty())
        assertFalse(thread.showFiltered.value)
        assertEquals(CommentSortOrder.OLDEST_FIRST, thread.order.value)
    }

    @Test fun repeatedCursorsAndOutOfOrderPagesCannotOverwriteNewSelection() = runTest {
        val thread = CommentThread(backgroundScope, Fields) { InteractionVersion(1, 1) }
        val old = CompletableDeferred<Unit>()
        thread.reload { cursor, _ ->
            if (cursor != null) old.await()
            CommentSlice(listOf(Row(1, 1, "旧")), "old")
        }
        val pending = launch(start = CoroutineStart.UNDISPATCHED) { thread.loadMore() }
        thread.clear()
        val calls = mutableListOf<String?>()
        thread.reload { cursor, _ ->
            calls += cursor
            CommentSlice(if (cursor == null) listOf(Row(1, 1, "新")) else
                listOf(Row(1, 1, "重复"), Row(2, 2, "续页")), "same")
        }
        old.complete(Unit)
        pending.join()
        thread.loadMore()
        thread.loadMore()
        assertEquals(listOf(null, "same"), calls)
        assertEquals(listOf("新", "续页"), thread.page.value.items.map { it.text })
        assertNull(thread.page.value.cursor)
    }

    @Test fun changingWorkImmediatelyClearsCachedRowsAndDropsUnstartedCalls() = runTest {
        val thread = CommentThread(backgroundScope, Fields) { InteractionVersion(1, 1) }
        backgroundScope.launch { thread.content.collect() }
        val first = mutableListOf<Long?>()
        val second = mutableListOf<Long?>()
        thread.reload { _, parent ->
            first += parent
            CommentSlice(listOf(Row(1, 7, "一")))
        }
        runCurrent()
        assertEquals(1, thread.content.value.items.size)
        thread.loadReplies(1)
        thread.clear()
        assertTrue(thread.content.value.items.isEmpty())
        thread.reload { _, parent ->
            second += parent
            CommentSlice(listOf(Row(1, 7, "二")))
        }
        runCurrent()
        assertEquals(listOf<Long?>(null), first)
        assertEquals(listOf<Long?>(null), second)
        assertEquals("二", thread.content.value.items.single().text)
    }

    @Test fun switchedAccountCannotPostThePreviousDraftOrPublishReplyFailure() = runTest {
        var version = InteractionVersion(1, 1)
        val drafts = CommentDrafts { version }
        val key = commentDraftKey("illust:1", null)
        drafts.edit(key, "第一条")
        val thread = CommentThread(backgroundScope, Fields) { version }
        val pending = CompletableDeferred<Unit>()
        thread.reload { _, parent ->
            if (parent != null) pending.await()
            CommentSlice(listOf(Row(1, 7, "一")))
        }
        thread.loadReplies(1)
        runCurrent()
        version = InteractionVersion(2, 2)
        pending.completeExceptionally(IllegalStateException("offline"))
        runCurrent()
        assertTrue(thread.repliesLoading.value.isEmpty())
        assertTrue(thread.repliesFailed.value.isEmpty())
        assertNull(drafts.submit("illust:1", null, null) { _, _, _ -> error("stale post") })
        assertFalse(thread.delete(1, 7, false) { error("stale deletion") })
    }

    @Test fun onlyKnownOwnCommentsCanBeDeletedAndFailureRestoresThem() = runTest {
        val thread = CommentThread(backgroundScope, Fields) { InteractionVersion(1, 1) }
        backgroundScope.launch { thread.content.collect() }
        val own = Row(2, 7, "自己")
        val other = Row(3, 8, "他人")
        thread.reload { _, _ -> CommentSlice(listOf(own, other)) }
        runCurrent()
        var calls = 0
        assertFalse(thread.delete(3, 7, false) { calls++ })
        assertFalse(thread.delete(2, 0, false) { calls++ })
        assertFalse(thread.delete(2, 7, true) { calls++ })
        assertFalse(thread.delete(404, 7, false) { calls++ })
        assertFailsWith<IllegalStateException> {
            thread.delete(2, 7, false) { calls++; error("offline") }
        }
        runCurrent()
        assertTrue(own in thread.content.value.items)
        assertTrue(thread.delete(2, 7, false) { calls++ })
        assertFalse(thread.delete(2, 7, false) { calls++ })
        runCurrent()
        assertEquals(2, calls)
        assertEquals(listOf(other), thread.content.value.items)
    }

    @Test fun replyStampAndCancellationPreserveIndependentVersions() = runTest {
        var version = InteractionVersion(1, 1)
        val drafts = CommentDrafts { version }
        val composer = CommentComposer("novel:5", Fields, drafts)
        composer.edit("主评论")
        composer.replyTo(Row(2, 7, "回复"), 1)
        val reply = composer.target.value
        assertEquals(1L, reply.root)
        assertEquals("@作者7 ", drafts.read(reply.key))
        composer.edit("@作者7 (star) 晚安")
        val stamp = drafts.submit(reply.work, reply.parent, 25) { text, id, sticker ->
            assertEquals("", text)
            assertEquals(2L, id)
            assertEquals(25L, sticker)
        }
        assertEquals(false, stamp)
        assertEquals("@作者7 (star) 晚安", drafts.read(reply.key))
        val gate = CompletableDeferred<Unit>()
        val old = async(start = CoroutineStart.UNDISPATCHED) {
            drafts.submit(reply.work, reply.parent, null) { _, _, _ -> gate.await() }
        }
        assertNull(drafts.submit(reply.work, reply.parent, 10) { _, _, _ -> error("duplicate") })
        runCurrent()
        composer.edit("")
        assertNull(composer.target.value.reply)
        assertEquals("主评论", drafts.read(composer.target.value.key))
        composer.replyTo(Row(2, 7, "回复"), 1)
        composer.edit("@作者7 (star) 晚安")
        gate.complete(Unit)
        assertEquals(false, old.await())
        val next = launch { drafts.submit(reply.work, 2, null) { _, _, _ -> CompletableDeferred<Unit>().await() } }
        runCurrent()
        next.cancelAndJoin()
        assertFalse(drafts.busy(reply.key))
        val switched = async {
            drafts.submit(reply.work, 2, null) { _, _, _ -> version = InteractionVersion(2, 2) }
        }
        switched.join()
        assertTrue(switched.isCancelled)
        assertEquals("@作者7 (star) 晚安", drafts.read(reply.key))
    }
}
