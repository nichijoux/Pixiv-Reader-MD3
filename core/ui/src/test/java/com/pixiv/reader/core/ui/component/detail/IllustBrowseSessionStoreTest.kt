package com.pixiv.reader.core.ui.component.detail

import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.Tag
import com.pixiv.api.model.User
import com.pixiv.reader.core.ui.component.actions.CardBlockRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class IllustBrowseSessionStoreTest {

    @Before
    fun setUp() {
        IllustBrowseSessionStore.clear()
    }

    private fun fakeIllust(id: Long): Illust = Illust(
        id = id,
        title = "work_$id",
        width = 800,
        height = 1200,
        image_urls = ImageUrls(large = "https://i.pximg.net/$id.jpg"),
    )

    @Test
    fun `发布列表后去重并按点击项定位且仅消费一次`() {
        val list = listOf(fakeIllust(1L), fakeIllust(2L), fakeIllust(2L), fakeIllust(3L))
        IllustBrowseSessionStore.publish(list, clickedId = 3L)

        // 不匹配 ID 不消费
        assertNull(IllustBrowseSessionStore.consumeFor(1L))

        val session = IllustBrowseSessionStore.consumeFor(3L)
        assertNotNull(session)
        assertEquals(listOf(1L, 2L, 3L), session!!.illustIds)
        assertEquals(2, session.initialIndex)
        assertEquals("https://i.pximg.net/2.jpg", session.seeds[2L]?.coverUrl)

        // 消费一次即清空
        assertNull(IllustBrowseSessionStore.consumeFor(3L))
    }

    @Test
    fun `单作品列表不创建横滑会话`() {
        IllustBrowseSessionStore.publish(listOf(fakeIllust(10L)), clickedId = 10L)
        assertNull(IllustBrowseSessionStore.consumeFor(10L))
    }

    @Test
    fun `无本地屏蔽配置也跳过服务端屏蔽作品和封面`() {
        val items = listOf(fakeIllust(11), fakeIllust(12).copy(is_muted = true), fakeIllust(13))
        IllustBrowseSessionStore.publish(items, 11)
        val session = checkNotNull(IllustBrowseSessionStore.consumeFor(11))
        assertEquals(listOf(11L, 13L), session.illustIds)
        assertEquals(setOf(11L, 13L), session.seeds.keys)
        assertEquals(0, session.initialIndex)
    }

    @Test
    fun `横滑按卡片的作品作者和原始标签规则过滤并保留点击位置`() {
        val rules = CardBlockRules(
            blockedIds = setOf("illust:2", "novel:1"),
            blockedUserIds = setOf(0L, 77L),
            mutedTags = setOf("cat"),
        )
        val items = listOf(
            fakeIllust(1).copy(user = User(id = 0)),
            fakeIllust(2).copy(type = "manga"),
            fakeIllust(3).copy(user = User(id = 77)),
            fakeIllust(4).copy(tags = listOf(Tag(), Tag(name = "  CaT "))),
            fakeIllust(5).copy(tags = listOf(Tag(name = "dog", translated_name = "cat"))),
            fakeIllust(6).copy(is_muted = true),
            fakeIllust(7),
        )
        IllustBrowseSessionStore.publish(items, 5, rules)
        val session = checkNotNull(IllustBrowseSessionStore.consumeFor(5))
        assertEquals(listOf(1L, 5L, 7L), session.illustIds)
        assertEquals(session.illustIds.toSet(), session.seeds.keys)
        assertEquals(1, session.initialIndex)
    }

    @Test
    fun `过滤后仅剩点击项或点击项已被屏蔽均清除旧会话`() {
        val items = (1L..3L).map(::fakeIllust)
        for (blocked in listOf(setOf("illust:1", "illust:3"), setOf("illust:2"))) {
            IllustBrowseSessionStore.publish(items, 2)
            IllustBrowseSessionStore.publish(items, 2, CardBlockRules(blockedIds = blocked))
            assertNull(IllustBrowseSessionStore.consumeFor(2))
        }
    }

    @Test
    fun `只用可浏览作品填满横滑窗口`() {
        val items = (1L..600L).map { fakeIllust(it).copy(is_muted = it % 2L == 0L) }
        IllustBrowseSessionStore.publish(items, 401)
        val session = checkNotNull(IllustBrowseSessionStore.consumeFor(401))
        assertEquals((201L..599L step 2).toList(), session.illustIds)
        assertEquals(401L, session.illustIds[session.initialIndex])
    }

    @Test
    fun `点击前部作品只读取去重后首窗且末尾作品向前补足`() {
        var reads = 0
        val list = object : AbstractList<Illust>() {
            override val size = 100_000
            override fun get(index: Int): Illust {
                reads++
                return fakeIllust((index / 2 + 1).toLong())
            }
        }
        IllustBrowseSessionStore.publish(list, 20L)
        val first = checkNotNull(IllustBrowseSessionStore.consumeFor(20L))
        assertEquals(399, reads)
        assertEquals((1L..200L).toList(), first.illustIds)
        IllustBrowseSessionStore.publish(list.take(500), 250L)
        val last = checkNotNull(IllustBrowseSessionStore.consumeFor(250L))
        assertEquals((51L..250L).toList(), last.illustIds)
        assertEquals(199, last.initialIndex)
    }

    @Test
    fun `超长列表按窗口裁剪且保留点击位置`() {
        val list = (1L..350L).map { fakeIllust(it) }
        IllustBrowseSessionStore.publish(list, clickedId = 250L)

        val session = IllustBrowseSessionStore.consumeFor(250L)
        assertNotNull(session)
        assertEquals(200, session!!.illustIds.size)
        assertEquals(250L, session.illustIds[session.initialIndex])
    }
}
