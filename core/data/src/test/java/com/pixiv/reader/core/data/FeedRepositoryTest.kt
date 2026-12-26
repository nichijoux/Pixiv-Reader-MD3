package com.pixiv.reader.core.data

import com.pixiv.api.auth.SessionManager
import com.pixiv.api.model.HomeIllustResponse
import com.pixiv.api.model.Illust
import com.pixiv.api.model.IllustResponse
import com.pixiv.api.model.Novel
import com.pixiv.api.model.NovelResponse
import com.pixiv.api.model.Tag
import com.pixiv.api.model.TrendingTag
import com.pixiv.api.model.TrendingTagsResponse
import com.pixiv.api.model.User
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.network.AppRequests
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.database.dao.FeedSnapshotDao
import com.pixiv.reader.core.database.entity.FeedSnapshotEntity
import com.pixiv.reader.core.network.feed.FeedSnapshotStore
import com.pixiv.reader.testing.FeedSamples
import java.lang.reflect.Proxy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedRepositoryTest {
    private val dao = object : FeedSnapshotDao {
        val rows = mutableMapOf<String, FeedSnapshotEntity>()
        override suspend fun get(feedKey: String) = rows[feedKey]
        override suspend fun upsert(entity: FeedSnapshotEntity) { rows[entity.feedKey] = entity }
        override suspend fun delete(feedKey: String) { rows.remove(feedKey) }
        override suspend fun deleteVariants(base: String) {
            rows.keys.removeAll { it == base || it.startsWith("$base:") }
        }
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
        return FeedRepository({ AppRequests(api) }, FeedSnapshotStore(dao, session))
    }

    @Test
    fun snapshotResumeKeepsChannelAndVisibilityOnTheNextRequest() = runTest {
        val calls = mutableListOf<String>()
        val feeds = repository(1) {
            calls += it
            when (it) {
                "getNextIllusts" -> IllustResponse(listOf(Illust(4)))
                "getNextNovels" -> NovelResponse(listOf(Novel(6)))
                else -> error(it)
            }
        }
        val rules = FeedFilter()
        val art = "https://app-api.pixiv.net/v1/illust/recommended?offset=2"
        val book = "https://app-api.pixiv.net/v1/novel/recommended?offset=3"
        val all = "https://app-api.pixiv.net/v1/novel/follow?restrict=all"
        feeds.saveHome(HomeFeed.RECOMMEND, rules, listOf(Illust(1)), art)
        feeds.saveNovels(rules, listOf(Novel(1)), book)
        val artCursor = requireNotNull(feeds.restoreHome(HomeFeed.RECOMMEND, rules)?.second)
        val bookCursor = requireNotNull(feeds.restoreNovels(rules)?.second)
        assertTrue(runCatching { feeds.home(HomeFeed.FOLLOW, artCursor) }.isFailure)
        assertTrue(runCatching { feeds.novels(NovelChannel.FOLLOW, bookCursor) }.isFailure)
        assertTrue(runCatching { feeds.novels(NovelChannel.FOLLOW, all) }.isFailure)
        assertTrue(calls.isEmpty())
        assertEquals(4L, feeds.home(HomeFeed.RECOMMEND, artCursor).items.single().id)
        assertEquals(6L, feeds.novels(NovelChannel.RECOMMEND, bookCursor).items.single().id)
        assertEquals(6L, feeds.novels(NovelChannel.FOLLOW, all, includePrivate = true).items.single().id)
        assertEquals(listOf("getNextIllusts", "getNextNovels", "getNextNovels"), calls)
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
        val rules = FeedFilter()
        for (tab in HomeFeed.entries) {
            val page = feeds.home(tab)
            assertNull(feeds.restoreHome(tab, rules))
            feeds.saveHome(tab, rules, page.items, page.nextPageUrl)
        }
        val offline = repository(1) { error("offline") }
        assertTrue(runCatching { offline.home(HomeFeed.RECOMMEND) }.isFailure)
        assertEquals(listOf(Illust(1)) to "r", offline.restoreHome(HomeFeed.RECOMMEND, rules))
        assertEquals(listOf(Illust(2)) to "f", offline.restoreHome(HomeFeed.FOLLOW, rules))
        assertNull(repository(2) { error(it) }.restoreHome(HomeFeed.FOLLOW, rules))
    }

    @Test
    fun sharedHiddenRowsNeverReachDiskAndEitherFilterDirectionRejectsOldCursor() = runTest {
        val feeds = repository(1) { error("offline") }
        val tab = HomeFeed.RECOMMEND
        val strict = FeedFilter(ContentFilterConfig(true, true), setOf("cloud", "tree"), setOf(77), blockedWorks = setOf("illust:11"))
        val rows = (FeedSamples.hidden + FeedSamples.filtered).map {
            Illust(it.id, title = "hidden", user = User(id = it.author), is_muted = it.muted,
                illust_ai_type = if (it.ai) 2 else 1, x_restrict = if (it.adult) 1 else 0,
                tags = it.tags.map { tag -> Tag(tag) })
        }
        val art = Illust(4, width = 480, height = 720)
        feeds.saveHome(tab, strict, rows + Illust(11, title = "hidden") + art, "next")
        assertFalse(dao.rows.values.single().payloadJson.contains("hidden"))
        val offline = repository(1) { error("offline") }
        assertEquals(listOf(art) to "next", offline.restoreHome(tab, strict.copy(mutedTags = setOf("tree", "cloud"))))
        for (changed in listOf(
            strict.copy(content = ContentFilterConfig(true, false)), strict.copy(content = ContentFilterConfig(false, true)),
            strict.copy(mutedTags = emptySet()), strict.copy(blockedUsers = emptySet()), strict.copy(blockedWorks = emptySet()),
        )) assertNull(offline.restoreHome(tab, changed))
        feeds.saveHome(tab, FeedFilter(), listOf(art), "other")
        assertNull(offline.restoreHome(tab, strict))
        assertEquals(1, dao.rows.size)
        feeds.saveHome(tab, strict, rows, null)
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun novelSnapshotsRespectLanguageBothFlagsAndAccount() = runTest {
        val feeds = repository(1) { error("offline") }
        val rules = FeedFilter(ContentFilterConfig(true, true), language = NovelLanguageFilter.JAPANESE)
        val book = Novel(1, language = "ja")
        feeds.saveNovels(rules, listOf(book, Novel(2, language = "zh"), book.copy(id = 3, is_x_restricted = true),
            book.copy(id = 4, novel_ai_type = 2), book.copy(id = 5, visible = false)), "cursor")
        assertEquals(listOf(book) to "cursor", feeds.restoreNovels(rules))
        assertNull(feeds.restoreNovels(rules.copy(language = NovelLanguageFilter.ALL)))
        assertNull(repository(2) { error(it) }.restoreNovels(rules))
    }

    @Test
    fun unmarkedSnapshotIsNeverAssumedCompatible() = runTest {
        val name = "1:${FeedSnapshotStore.KEY_HOME_RECOMMEND}"
        dao.upsert(FeedSnapshotEntity(feedKey = name, payloadJson = """[{"id":1}]""", nextUrl = "old"))
        val feeds = repository(1) { error("offline") }
        assertNull(feeds.restoreHome(HomeFeed.RECOMMEND, FeedFilter()))
        feeds.saveHome(HomeFeed.RECOMMEND, FeedFilter(), listOf(Illust(2)), null)
        assertFalse(name in dao.rows)
    }

    @Test
    fun trendingTagsNeverCarryAnUnfilteredIllustration() = runTest {
        val feeds = repository(1) { TrendingTagsResponse(listOf(TrendingTag("tag", illust = Illust(7, title = "hidden")))) }
        assertEquals(listOf(TrendingTag("tag")), feeds.trendingTags())
        assertFalse(dao.rows.values.single().payloadJson.contains("hidden"))
        assertEquals(listOf(TrendingTag("tag")), feeds.restoreTags())
    }

    @Test
    fun tagsPersistOnlyTheDisplayedTen() = runTest {
        val tags = (1..12).map { TrendingTag(tag = it.toString()) }
        val feeds = repository(1) { TrendingTagsResponse(tags) }
        assertEquals(tags.take(10), feeds.trendingTags())
        assertEquals(tags.take(10), feeds.restoreTags())
    }
}
