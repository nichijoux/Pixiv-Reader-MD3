package com.pixiv.reader.core.network.favorite

import com.pixiv.reader.shared.bookmarkWork
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.api.model.BookmarkDetail
import com.pixiv.api.model.BookmarkTag
import com.pixiv.api.model.ListBookmarkTag
import com.pixiv.api.model.NullResponse
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.network.AppRequests
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FavoriteActionsTest {
    @Test
    fun `同用户快速取消再关注且双失败会恢复最初状态`() = runTest {
        val removeGate = CompletableDeferred<Unit>()
        val addGate = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        val actions = FavoriteActions(followApi(
            follow = { id, restrict ->
                calls += "add:$id:$restrict"
                addGate.await()
                error("add failed")
            },
            unfollow = { id ->
                calls += "remove:$id"
                removeGate.await()
                error("remove failed")
            },
        ))
        actions.follows.initial(1L, true)
        val remove = async { actions.follow(1L, false) }
        runCurrent()
        val add = async { actions.follow(1L, true, privateOnly = true) }
        runCurrent()
        assertEquals(listOf("remove:1"), calls)
        assertEquals(false, actions.followStates.value[1L]?.isOn)

        removeGate.complete(Unit)
        runCurrent()
        assertTrue(remove.await().isFailure)
        assertEquals(listOf("remove:1", "add:1:private"), calls)
        addGate.complete(Unit)
        assertTrue(add.await().isFailure)
        assertEquals(true, actions.followStates.value[1L]?.isOn)
    }

    @Test
    fun `后续失败回滚到前一笔成功后的状态`() = runTest {
        val addGate = CompletableDeferred<Unit>()
        val removeGate = CompletableDeferred<Unit>()
        val actions = FavoriteActions(followApi(
            follow = { _, _ -> addGate.await() },
            unfollow = { _ -> removeGate.await(); error("failed") },
        ))
        actions.follows.initial(1L, false)
        val add = async { actions.follow(1L, true) }
        runCurrent()
        val remove = async { actions.follow(1L, false) }
        runCurrent()
        assertEquals(true, actions.followStates.value[1L]?.isOn)
        addGate.complete(Unit)
        runCurrent()
        assertTrue(add.await().isSuccess)
        assertEquals(false, actions.followStates.value[1L]?.isOn)
        removeGate.complete(Unit)
        assertTrue(remove.await().isFailure)
        assertEquals(true, actions.followStates.value[1L]?.isOn)
    }

    @Test
    fun `不同用户的关注请求不互相等待`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val started = mutableSetOf<Long>()
        val actions = FavoriteActions(followApi(follow = { id, _ -> started += id; gate.await() }))
        actions.follows.initial(1L, false)
        actions.follows.initial(2L, false)
        val first = async { actions.follow(1L, true) }
        val second = async { actions.follow(2L, true) }
        runCurrent()

        assertEquals(setOf(1L, 2L), started)
        assertEquals(mapOf(1L to true, 2L to true), actions.followStates.value.mapValues { it.value.isOn })
        gate.complete(Unit)
        assertTrue(first.await().isSuccess)
        assertTrue(second.await().isSuccess)
    }

    @Test
    fun `取消在途请求会回滚并释放同用户锁`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        val actions = FavoriteActions(followApi(
            follow = { _, _ -> calls += "add"; gate.await() },
            unfollow = { _ -> calls += "remove" },
        ))
        actions.follows.initial(1L, false)
        val first = async { actions.follow(1L, true) }
        runCurrent()
        val second = async { actions.follow(1L, false) }
        runCurrent()
        assertEquals(listOf("add"), calls)
        first.cancelAndJoin()

        assertTrue(first.isCancelled)
        assertTrue(second.await().isSuccess)
        assertEquals(listOf("add", "remove"), calls)
        assertEquals(false, actions.followStates.value[1L]?.isOn)
    }

    @Test
    fun `取消等待锁的操作不回滚正在执行的关注`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        val actions = FavoriteActions(followApi(
            follow = { _, _ -> calls += "add"; gate.await() },
            unfollow = { _ -> calls += "remove" },
        ))
        actions.follows.initial(1L, false)
        val first = async { actions.follow(1L, true) }
        runCurrent()
        val second = async { actions.follow(1L, false) }
        runCurrent()
        second.cancelAndJoin()
        assertEquals(listOf("add"), calls)
        assertEquals(true, actions.followStates.value[1L]?.isOn)
        gate.complete(Unit)
        assertTrue(first.await().isSuccess)
        assertEquals(true, actions.followStates.value[1L]?.isOn)
        assertTrue(actions.follow(1L, false).isSuccess)
        assertEquals(listOf("add", "remove"), calls)
    }

    @Test
    fun `快速收藏再取消双失败恢复原值且同号小说不受阻`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        val actions = FavoriteActions(object : AppApi by unsupportedApi() {
            override suspend fun bookmarkIllust(illustId: Long, restrict: String, tags: List<String>): NullResponse {
                calls += "illust:add"
                gate.await()
                error("add failed")
            }

            override suspend fun unbookmarkIllust(illustId: Long): NullResponse {
                calls += "illust:remove"
                error("remove failed")
            }

            override suspend fun bookmarkNovel(novelId: Long, restrict: String, tags: List<String>): NullResponse {
                calls += "novel:add"
                return NullResponse()
            }
        })
        val add = async { actions.toggleFavorite(bookmarkWork(1L, false), true) }
        runCurrent()
        val remove = async { actions.toggleFavorite(bookmarkWork(1L, false), false) }
        val novel = async { actions.toggleFavorite(bookmarkWork(1L, true), true) }
        runCurrent()
        assertEquals(listOf("illust:add", "novel:add"), calls)
        assertEquals(true, actions.known(bookmarkWork(1L, false)))
        assertTrue(novel.await().isSuccess)

        gate.complete(Unit)
        assertTrue(add.await().isFailure)
        assertTrue(remove.await().isFailure)
        assertEquals(listOf("illust:add", "novel:add", "illust:remove"), calls)
        assertEquals(false, actions.known(bookmarkWork(1L, false)))
        assertEquals(true, actions.known(bookmarkWork(1L, true)))
    }

    @Test
    fun `切换账号后旧小说收藏不得回滚新值或续发排队请求`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val actions = FavoriteActions(object : AppApi by unsupportedApi() {
            override suspend fun bookmarkNovel(novelId: Long, restrict: String, tags: List<String>): NullResponse {
                gate.await()
                error("old session")
            }
        })
        val old = async { actions.toggleFavorite(bookmarkWork(1L, true), true) }
        runCurrent()
        val queued = async { actions.toggleFavorite(bookmarkWork(1L, true), false) }
        runCurrent()
        actions.clearSessionOverrides()
        actions.initial(bookmarkWork(1L, true), true)
        gate.complete(Unit)

        assertTrue(old.await().isFailure)
        queued.join()
        assertTrue(queued.isCancelled)
        assertEquals(true, actions.known(bookmarkWork(1L, true)))
    }

    @Test
    fun `公开和私密收藏的取消均只调用删除接口`() = runTest {
        val deleted = mutableListOf<Long>()
        val api = object : AppApi by unsupportedApi() {
            override suspend fun bookmarkIllust(illustId: Long, restrict: String, tags: List<String>): NullResponse =
                throw AssertionError("取消不得调用添加收藏")

            override suspend fun unbookmarkIllust(illustId: Long): NullResponse {
                deleted += illustId
                return NullResponse()
            }
        }
        val actions = FavoriteActions(api)
        for ((id, restrict) in listOf(1L to "public", 2L to "private")) {
            actions.initial(bookmarkWork(id, false), true)
            assertTrue(actions.toggleFavorite(bookmarkWork(id, false), false, restrict, listOf("tag")).isSuccess)
            assertEquals(false, actions.known(bookmarkWork(id, false)))
        }
        assertEquals(listOf(1L, 2L), deleted)
        assertFalse(actions.marks.value.any { (key, mark) -> key.startsWith("illust:") && mark.enabled == true })
    }

    @Test
    fun `未指定可见性时遵循默认收藏可见性配置`() = runTest {
        val recorded = mutableListOf<String>()
        val api = object : AppApi by unsupportedApi() {
            override suspend fun bookmarkIllust(illustId: Long, restrict: String, tags: List<String>): NullResponse {
                recorded += "illust:$illustId:$restrict"
                return NullResponse()
            }

            override suspend fun bookmarkNovel(novelId: Long, restrict: String, tags: List<String>): NullResponse {
                recorded += "novel:$novelId:$restrict"
                return NullResponse()
            }
        }
        val actions = FavoriteActions(api)
        actions.defaultBookmarkRestrict = "private"
        assertTrue(actions.toggleFavorite(bookmarkWork(10L, false), true).isSuccess)
        assertTrue(actions.toggleFavorite(bookmarkWork(20L, true), true).isSuccess)
        assertTrue(actions.toggleFavorite(bookmarkWork(30L, false), true, restrict = "public").isSuccess)
        assertEquals(listOf("illust:10:private", "novel:20:private", "illust:30:public"), recorded)
    }

    @Test
    fun `追更按作品类型转发请求并将失败交给页面`() = runTest {
        val calls = mutableListOf<Long>()
        val api = object : AppApi by unsupportedApi() {
            override suspend fun addWatchlistManga(seriesId: Long): NullResponse {
                calls.add(seriesId)
                return NullResponse()
            }

            override suspend fun removeWatchlistNovel(seriesId: Long): NullResponse {
                calls.add(seriesId)
                error("请求失败")
            }
        }
        val actions = FavoriteActions(api)
        assertTrue(actions.watch(1L, false, true).isSuccess)
        assertTrue(actions.watch(2L, true, false).isFailure)
        assertEquals(listOf(1L, 2L), calls)
    }

    @Test fun batchLookupDistinguishesTypesAndNeverAppliesAnUnconfirmedResponse() = runTest {
        val calls = mutableListOf<String>()
        val api = object : AppApi by unsupportedApi() {
            override suspend fun getIllustBookmarkDetail(illustId: Long): ListBookmarkTag {
                calls += "illust:$illustId"
                return ListBookmarkTag(BookmarkDetail(true, "private"))
            }

            override suspend fun getNovelBookmarkDetail(novelId: Long): ListBookmarkTag {
                calls += "novel:$novelId"
                return ListBookmarkTag()
            }
        }
        val requests = AppRequests(api)
        val actions = FavoriteActions(api)
        assertEquals(BookmarkDetail(true, "private"), requests.readBookmark(42, novel = false))
        assertEquals(null, requests.readBookmark(42, novel = true))
        assertEquals(listOf("illust:42", "novel:42"), calls)
        assertTrue(actions.marks.value.keys.none { it.startsWith("illust:") })
        assertTrue(actions.marks.value.keys.none { it.startsWith("novel:") })
    }

    @Test fun repeatedIllustrationWriteSharesOneRequestAndResult() = runTest {
        val gate = CompletableDeferred<Unit>()
        val requests = mutableListOf<Triple<Long, String, List<String>>>()
        val actions = FavoriteActions(object : AppApi by unsupportedApi() {
            override suspend fun bookmarkIllust(illustId: Long, restrict: String, tags: List<String>): NullResponse {
                requests += Triple(illustId, restrict, tags)
                gate.await()
                return NullResponse()
            }
        })
        val submissions = List(2) { async { actions.toggleFavorite(bookmarkWork(42, false), true, "private", listOf("海")) } }
        runCurrent()
        assertEquals(true, actions.known(bookmarkWork(42L, false)))
        gate.complete(Unit)
        submissions.forEach { assertTrue(it.await().isSuccess) }
        assertEquals(listOf(Triple(42L, "private", listOf("海"))), requests)
    }

    @Test fun novelEditorKeepsFailedPrivateDraftAndCannotConsumeAnotherTarget() = runTest {
        var selectedId = 42L
        val gate = CompletableDeferred<Unit>()
        val requests = mutableListOf<Triple<Long, String, List<String>>>()
        val api = object : AppApi by unsupportedApi() {
            override suspend fun getNovelBookmarkDetail(novelId: Long) =
                ListBookmarkTag(BookmarkDetail(true, "private", listOf(BookmarkTag("海"))))

            override suspend fun bookmarkNovel(novelId: Long, restrict: String, tags: List<String>): NullResponse {
                requests += Triple(novelId, restrict, tags)
                if (requests.size == 1) error("offline")
                gate.await()
                return NullResponse()
            }
        }
        val actions = FavoriteActions(api)
        val editor = actions.editor(this, { bookmarkWork(selectedId, true) }, { false }, { actions.tags(true, it) })
        editor.bind(true)
        runCurrent()
        editor.open()
        editor.createTag(" 夜 ")
        assertTrue(editor.save().isFailure)
        assertEquals(true, actions.known(bookmarkWork(42L, true)))
        assertEquals(listOf("海", "夜"), editor.state.value.draft.tags)
        val old = async { editor.save() }
        runCurrent()
        editor.close()
        selectedId = 7L
        editor.bind(false)
        editor.open()
        editor.createTag("新")
        gate.complete(Unit)
        old.join()
        assertTrue(old.isCancelled)
        assertTrue(editor.isOpen.value)
        assertEquals(listOf("新"), editor.state.value.draft.tags)
        assertEquals("public", editor.committedPrivate.value.restrict)
        assertFalse("novel:7" in actions.marks.value)
        assertEquals(List(2) { Triple(42L, "private", listOf("海", "夜")) }, requests)
    }

    @Test fun confirmedEditsSyncPrivateTagsWithoutOverwritingAnotherOpenDraft() = runTest {
        var writes = 0
        val api = object : AppApi by unsupportedApi() {
            override suspend fun bookmarkIllust(illustId: Long, restrict: String, tags: List<String>): NullResponse {
                writes++
                return NullResponse()
            }
        }
        val actions = FavoriteActions(api)
        val detail = actions.editor(backgroundScope, { bookmarkWork(5L, false) }, { false }, { actions.tags(false, it) })
        detail.observeConfirmedEdits()
        detail.bind(false)
        actions.toggleFavorite(bookmarkWork(5, false), true, "private", listOf("星"))
        runCurrent()
        assertEquals("private", detail.committedPrivate.value.restrict)
        assertEquals(listOf("星"), detail.state.value.draft.tags)
        detail.open()
        detail.createTag("光")
        actions.toggleFavorite(bookmarkWork(5, false), true, "public", listOf("月"))
        runCurrent()
        assertEquals("public", detail.committedPrivate.value.restrict)
        assertEquals(listOf("星", "光"), detail.state.value.draft.tags)
        assertEquals(2, writes)
        actions.clearSessionOverrides()
        assertTrue(actions.bookmarks.confirmed.value.isEmpty())
    }

    @Test fun duplicatePrivateFollowsAndSameIdSeriesAreScopedByRelation() = runTest {
        val gate = CompletableDeferred<Unit>()
        val requests = mutableListOf<String>()
        val actions = FavoriteActions(object : AppApi by unsupportedApi() {
            override suspend fun followUser(userId: Long, restrict: String): NullResponse {
                requests += "follow:$userId:$restrict"
                gate.await()
                return NullResponse()
            }

            override suspend fun addWatchlistManga(seriesId: Long): NullResponse {
                requests += "manga:$seriesId"
                gate.await()
                return NullResponse()
            }

            override suspend fun addWatchlistNovel(seriesId: Long): NullResponse {
                requests += "novel:$seriesId"
                gate.await()
                return NullResponse()
            }
        })
        val submissions = List(2) {
            listOf(
                async { actions.follow(7, true, privateOnly = true) },
                async { actions.watch(7, false, true) },
                async { actions.watch(7, true, true) },
            )
        }.flatten()
        runCurrent()
        gate.complete(Unit)
        submissions.forEach { assertTrue(it.await().isSuccess) }
        assertEquals(listOf("follow:7:private", "manga:7", "novel:7"), requests)
        assertEquals(ToggleUiState.ON, actions.watchStates(false).value[7L])
        assertEquals(ToggleUiState.ON, actions.watchStates(true).value[7L])
        assertEquals(ToggleUiState.ON, actions.follows.initial(7L, false))
        actions.clearSessionOverrides()
        assertTrue(actions.watchStates(false).value.isEmpty())
        assertTrue(actions.watchStates(true).value.isEmpty())
        assertTrue(actions.followStates.value.isEmpty())
    }

    private fun followApi(
        follow: suspend (Long, String) -> Unit = { _, _ -> throw AssertionError("unexpected follow") },
        unfollow: suspend (Long) -> Unit = { throw AssertionError("unexpected unfollow") },
    ): AppApi = object : AppApi by unsupportedApi() {
        override suspend fun followUser(userId: Long, restrict: String): NullResponse {
            follow(userId, restrict)
            return NullResponse()
        }

        override suspend fun unfollowUser(userId: Long): NullResponse {
            unfollow(userId)
            return NullResponse()
        }
    }

    private fun unsupportedApi(): AppApi = Proxy.newProxyInstance(
        AppApi::class.java.classLoader,
        arrayOf(AppApi::class.java),
    ) { _, method, _ -> throw AssertionError("unexpected API: ${method.name}") } as AppApi
}
