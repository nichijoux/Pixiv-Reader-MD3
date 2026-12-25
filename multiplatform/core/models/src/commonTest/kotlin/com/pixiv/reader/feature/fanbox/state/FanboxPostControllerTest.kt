package com.pixiv.reader.feature.fanbox.state

import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.network.fanbox.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FanboxPostControllerTest {
    private val post = FanboxPostPreview(
        "8", "图集", "sea", null, null, 0, false, false, "", "说明", listOf("海"), 1, 0,
    )
    private val image = FanboxSection.Image("https://downloads.fanbox.cc/one", null, 45, 80)
    private val reply = FanboxCommentPreview(null, "读者留言", null)
    private val article = FanboxArticle(post, listOf(image), false)
    private val rules = FeedFilter()

    private open inner class Source : FanboxSource {
        override suspend fun posts(cursor: String?) = error("不应重刷首页")
        override suspend fun creators() = error("不应重刷作者")
        override suspend fun article(postId: String) = article
        override suspend fun plans(creator: String) = listOf(FanboxPlanPreview("图集", null, 300))
        override suspend fun replies(postId: String): List<FanboxCommentPreview>? = listOf(reply)
    }

    @Test fun earlyCommentsStayHiddenUntilPostIsConfirmedAndRestrictedPlansRetryAlone() = runTest {
        val gate = CompletableDeferred<Unit>()
        var reads = 0
        var plans = 0
        var comments = 0
        val source = object : Source() {
            override suspend fun article(postId: String): FanboxArticle {
                reads++
                gate.await()
                return article.copy(post = post.copy(isRestricted = true))
            }
            override suspend fun plans(creator: String): List<FanboxPlanPreview> {
                if (++plans == 1) error("暂时无法加载方案")
                return super.plans(creator)
            }
            override suspend fun replies(postId: String): List<FanboxCommentPreview>? {
                comments++
                return super.replies(postId)
            }
        }
        val controller = FanboxPostController(this, source)
        controller.select("8", rules)
        runCurrent()
        assertEquals(1, comments)
        assertIs<FanboxCommentsState.Loading>(controller.state.value.comments)
        gate.complete(Unit)
        runCurrent()
        val locked = controller.state.value
        val content = assertIs<FanboxPostState.Loaded>(locked.post)
        assertTrue(content.sections.isEmpty())
        assertNull(content.post.excerpt)
        assertIs<FanboxCommentsState.Locked>(locked.comments)
        assertIs<FanboxPlansState.Error>(locked.plans)
        controller.retryComments()
        controller.retryPlans()
        controller.retryPlans()
        runCurrent()
        assertEquals(listOf(1, 2, 1), listOf(reads, plans, comments))
        assertEquals(locked.post, controller.state.value.post)
        assertEquals(300, assertIs<FanboxPlansState.Loaded>(controller.state.value.plans).items.single().fee)
    }

    @Test fun articleAndCommentsRetryOnlyTheFailedPart() = runTest {
        var articles = 0
        var comments = 0
        val controller = FanboxPostController(this, object : Source() {
            override suspend fun article(postId: String): FanboxArticle {
                if (++articles == 1) error("正文读取失败")
                return article
            }
            override suspend fun replies(postId: String): List<FanboxCommentPreview> {
                if (++comments == 1) error("评论读取失败")
                return listOf(reply)
            }
        })
        controller.select("8", rules)
        runCurrent()
        assertIs<FanboxPostState.Error>(controller.state.value.post)
        controller.retry()
        runCurrent()
        val content = assertIs<FanboxPostState.Loaded>(controller.state.value.post)
        assertEquals(listOf(image), content.sections)
        assertEquals(1, comments)
        assertIs<FanboxCommentsState.Error>(controller.state.value.comments)
        controller.retryComments()
        runCurrent()
        assertEquals(FanboxCommentsState.Loaded(listOf(reply)), controller.state.value.comments)
        assertEquals(2, articles)
        assertEquals(2, comments)
    }

    @Test fun delayedSuccessAndFailureAfterReturningToSameIdCannotRestoreAnOldVisit() = runTest {
        val release = CompletableDeferred<Unit>()
        var old = true
        val controller = FanboxPostController(this, object : Source() {
            override suspend fun article(postId: String): FanboxArticle {
                if (old) return withContext(NonCancellable) { release.await(); article }
                return article.copy(post = post.copy(id = postId, title = "本次"))
            }
            override suspend fun replies(postId: String): List<FanboxCommentPreview> {
                if (old) withContext(NonCancellable) { release.await(); error("前次失败") }
                return listOf(reply)
            }
        })
        controller.select("8", rules)
        runCurrent()
        old = false
        controller.select("9", rules)
        runCurrent()
        controller.select("8", rules)
        runCurrent()
        release.complete(Unit)
        runCurrent()
        assertEquals("本次", controller.state.value.post.postOrNull?.title)
        assertEquals(FanboxCommentsState.Loaded(listOf(reply)), controller.state.value.comments)
        controller.select("8", rules.copy(mutedTags = setOf("海")))
        assertNull(controller.state.value.post.postOrNull)
        runCurrent()
        assertIs<FanboxPostState.Filtered>(controller.state.value.post)
        assertIs<FanboxCommentsState.Locked>(controller.state.value.comments)
    }

    @Test fun loginRequiredAndChangedSessionNeverReuseACachedBody() = runTest {
        var authorized = true
        val controller = FanboxPostController(this, object : Source() {
            override suspend fun article(postId: String): FanboxArticle {
                if (!authorized) throw FanboxLoginRequired()
                return article
            }
        })
        controller.select("8", rules)
        runCurrent()
        assertEquals(post, controller.state.value.post.postOrNull)
        authorized = false
        controller.select("8", rules, newSession = true)
        runCurrent()
        assertIs<FanboxPostState.LoginRequired>(controller.state.value.post)
        assertIs<FanboxCommentsState.Locked>(controller.state.value.comments)
        authorized = true
        controller.retry()
        runCurrent()
        assertEquals(post, controller.state.value.post.postOrNull)
        controller.select("wrong", rules)
        runCurrent()
        assertIs<FanboxPostState.Error>(controller.state.value.post)
    }
}
