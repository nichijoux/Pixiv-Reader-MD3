package com.pixiv.reader.core.network.fanbox

import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.model.MAX_FILTERED_PAGE_FILLS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FanboxHomeTest {
    private val author = FanboxActor("7", "海", null)
    private val creator = FanboxCreatorPreview("sea", author, null, null, false, true, false, emptyList())
    private val post = FanboxPostPreview("8", "图集", "sea", author, null, 0, false, false, "", null, null, 1, 0)
    private val rules = FeedFilter(content = ContentFilterConfig(hideR18 = true), mutedTags = setOf("hidden"))

    @Test fun missingOrExpiredSessionClearsOnlyPrivateRowsAndCanRecover() = runTest {
        var valid = false
        var creatorRequests = 0
        val home = FanboxHome(this, { if (valid) FanboxFeedPage(listOf(post), "next") else null }, {
            creatorRequests++
            listOf(creator)
        }) { error("授权失效不应重复提示刷新失败") }
        home.bind(rules)
        runCurrent()
        assertTrue(home.posts.value.expired)
        assertEquals(LoadState.Content(listOf(creator)), home.creators.result.value)
        valid = true
        home.retry()
        runCurrent()
        assertEquals(post.id, home.posts.value.visiblePostId(post.id))
        assertEquals(2, creatorRequests)
        valid = false
        home.loadMorePosts()
        runCurrent()
        assertTrue(home.posts.value.expired)
        assertTrue(home.posts.value.items.isEmpty())
        assertNull(home.posts.value.visiblePostId(post.id))
        assertNull(home.posts.value.cursor)
        assertEquals(LoadState.Content(listOf(creator)), home.creators.result.value)
    }

    @Test fun filteredPagesAreBoundedAndRetryKeepsTheExactCursor() = runTest {
        val calls = mutableListOf<String?>()
        var failOnce = true
        val home = FanboxHome(this, { cursor ->
            calls += cursor
            val page = cursor?.toInt() ?: 0
            when {
                page <= MAX_FILTERED_PAGE_FILLS -> FanboxFeedPage(listOf(
                    post.copy(hasAdultContent = true), post.copy(tags = listOf(" Hidden ")),
                ), (page + 1).toString())
                failOnce -> { failOnce = false; error("离线") }
                else -> FanboxFeedPage(listOf(post, post), "1")
            }
        }, { emptyList() }) {}
        home.bind(rules)
        runCurrent()
        assertEquals(1 + MAX_FILTERED_PAGE_FILLS, calls.size)
        assertTrue(home.posts.value.items.isEmpty())
        val last = (MAX_FILTERED_PAGE_FILLS + 1).toString()
        assertEquals(last, home.posts.value.cursor)
        home.loadMorePosts()
        home.loadMorePosts()
        runCurrent()
        assertTrue(home.posts.value.failed)
        home.retry()
        runCurrent()
        assertEquals(listOf(last, last), calls.takeLast(2))
        assertEquals(listOf(post), home.posts.value.items)
        assertNull(home.posts.value.cursor)
        assertFalse(home.posts.value.failed)
    }

    @Test fun creatorRetryAndPostRefreshNeverReplaceEachOthersSuccessfulData() = runTest {
        var posts = 0
        var creators = 0
        var failures = 0
        val home = FanboxHome(this, {
            if (++posts == 2) error("离线")
            FanboxFeedPage(listOf(post), "tail")
        }, {
            if (++creators != 2) error("无响应")
            listOf(creator, creator.copy(creatorId = "other", hasAdultContent = true))
        }) { failures++ }
        home.bind(rules)
        runCurrent()
        assertIs<LoadState.Error>(home.creators.result.value)
        home.loadCreators(false)
        runCurrent()
        assertEquals(1, posts)
        home.refreshPosts()
        home.loadCreators(true)
        runCurrent()
        assertEquals(2, failures)
        assertEquals(LoadState.Content(listOf(creator)), home.creators.result.value)
        assertEquals(listOf(post), home.posts.value.items)
        assertEquals("tail", home.posts.value.cursor)
        assertFalse(home.posts.value.refreshing)
        assertFalse(home.creators.refreshing.value)
    }

    @Test fun lateExpiryAndCreatorFailureCannotOverrideNewFiltersOrCookie() = runTest {
        val release = CompletableDeferred<Unit>()
        var old = true
        val home = FanboxHome(this, {
            if (old) withContext(NonCancellable) { release.await(); null }
            else FanboxFeedPage(listOf(post, post.copy(id = "22", user = null)), null)
        }, {
            if (old) withContext(NonCancellable) { release.await(); error("旧登录") }
            else listOf(creator)
        }) {}
        home.bind(rules)
        runCurrent()
        old = false
        home.bind(rules.copy(blockedUsers = setOf(7L)), newSession = true)
        runCurrent()
        release.complete(Unit)
        runCurrent()
        assertFalse(home.posts.value.expired)
        assertEquals(listOf("22"), home.posts.value.items.map { it.id })
        assertEquals(LoadState.Content(emptyList()), home.creators.result.value)
        home.bind(rules)
        runCurrent()
        assertEquals(listOf("8", "22"), home.posts.value.items.map { it.id })
    }
}
