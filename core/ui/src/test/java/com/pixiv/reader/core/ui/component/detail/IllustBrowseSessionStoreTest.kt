package com.pixiv.reader.core.ui.component.detail

import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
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
    fun `超长列表按窗口裁剪且保留点击位置`() {
        val list = (1L..350L).map { fakeIllust(it) }
        IllustBrowseSessionStore.publish(list, clickedId = 250L)

        val session = IllustBrowseSessionStore.consumeFor(250L)
        assertNotNull(session)
        assertEquals(200, session!!.illustIds.size)
        assertEquals(250L, session.illustIds[session.initialIndex])
    }
}
