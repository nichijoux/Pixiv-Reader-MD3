package com.pixiv.reader.core.data

import com.pixiv.api.auth.SessionManager
import com.pixiv.api.model.HomeIllustResponse
import com.pixiv.api.model.Illust
import com.pixiv.api.model.IllustResponse
import com.pixiv.api.model.TrendingTag
import com.pixiv.api.model.TrendingTagsResponse
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.database.dao.FeedSnapshotDao
import com.pixiv.reader.core.database.entity.FeedSnapshotEntity
import com.pixiv.reader.core.network.feed.FeedSnapshotStore
import java.lang.reflect.Proxy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedRepositoryTest {
    private val dao = object : FeedSnapshotDao {
        val rows = mutableMapOf<String, FeedSnapshotEntity>()
        override suspend fun get(feedKey: String) = rows[feedKey]
        override suspend fun upsert(entity: FeedSnapshotEntity) { rows[entity.feedKey] = entity }
        override suspend fun delete(feedKey: String) { rows.remove(feedKey) }
        override suspend fun clearAll() = rows.clear()
    }

    private fun repository(uid: Long, reply: (String) -> Any): FeedRepository {
        val session = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SessionManager::class.java)) { _, method, _ ->
            check(method.name == "getLoggedInUid")
            uid
        } as SessionManager
        val api = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AppApi::class.java)) { _, method, _ ->
            reply(method.name)
        } as AppApi
        return FeedRepository({ api }, FeedSnapshotStore(dao, session))
    }

    @Test
    fun snapshotsKeepCursorAndSeparateTabAndAccount() = runTest {
        val feeds = repository(1) {
            when (it) {
                "getRecommendedIllusts" -> HomeIllustResponse(listOf(Illust(1)), next_url = "r")
                "getFollowingIllusts" -> IllustResponse(listOf(Illust(2)), "f")
                else -> error(it)
            }
        }
        feeds.home(HomeFeed.RECOMMEND)
        feeds.home(HomeFeed.FOLLOW)
        val offline = repository(1) { error("offline") }
        assertTrue(runCatching { offline.home(HomeFeed.RECOMMEND) }.isFailure)
        assertEquals(listOf(Illust(1)) to "r", offline.restoreHome(HomeFeed.RECOMMEND))
        assertEquals(listOf(Illust(2)) to "f", offline.restoreHome(HomeFeed.FOLLOW))
        assertNull(repository(2) { error(it) }.restoreHome(HomeFeed.FOLLOW))
    }

    @Test
    fun tagsPersistOnlyTheDisplayedTen() = runTest {
        val tags = (1..12).map { TrendingTag(tag = it.toString()) }
        val feeds = repository(1) { TrendingTagsResponse(tags) }
        assertEquals(tags.take(10), feeds.trendingTags())
        assertEquals(tags.take(10), feeds.restoreTags())
    }
}
