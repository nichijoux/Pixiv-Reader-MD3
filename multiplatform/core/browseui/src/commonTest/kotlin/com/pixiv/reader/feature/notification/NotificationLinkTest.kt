package com.pixiv.reader.feature.notification

import com.pixiv.reader.core.network.model.InboxItem
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class NotificationLinkTest {

    @Test fun groupingIsRestrictedToTheRootAndInvalidLinksNeverDispatch() {
        val item = InboxItem(7L, "关注", null, null, null, false, "pixiv://users/123", "本周", false)
        val calls = mutableListOf<String>()
        fun open(row: InboxItem, inGroup: Boolean = false) = row.openNotificationLink(
            if (inGroup) null else { id, title -> calls += "group/$id/$title" },
            { calls += "user/$it" }, { calls += "illust/$it" }, { calls += "novel/$it" },
        )
        assertTrue(open(item))
        assertTrue(open(item, inGroup = true))
        assertFalse(open(item.copy(id = 0)))
        for (link in listOf("pixiv://novels/1/2", "pixiv://illusts/+7", "pixiv:///users/2", "https://example.invalid", null)) {
            assertFalse(open(item.copy(target = link), inGroup = true))
        }
        assertTrue(open(item.copy(groupUnread = null, target = "pixiv://illust/4?x=2")))
        assertTrue(open(item.copy(groupUnread = null, target = "pixiv://novels/5/")))
        assertEquals(listOf("group/7/本周", "user/123", "illust/4", "novel/5"), calls)
    }

    @Test
    fun `null 与空串返回 Unknown`() {
        assertEquals(NotificationTarget.Unknown, parseNotificationTarget(null))
        assertEquals(NotificationTarget.Unknown, parseNotificationTarget(""))
        assertEquals(NotificationTarget.Unknown, parseNotificationTarget("   "))
    }

    @Test
    fun `非 pixiv scheme 返回 Unknown`() {
        assertEquals(NotificationTarget.Unknown, parseNotificationTarget("https://users/123"))
        assertEquals(NotificationTarget.Unknown, parseNotificationTarget("pixiv://"))
    }

    @Test
    fun `官方复数形式可解析`() {
        assertEquals(NotificationTarget.User(123L), parseNotificationTarget("pixiv://users/123"))
        assertEquals(NotificationTarget.Illust(456L), parseNotificationTarget("pixiv://illusts/456"))
        assertEquals(NotificationTarget.Novel(789L), parseNotificationTarget("pixiv://novels/789"))
    }

    @Test
    fun `应用内单数形式可解析`() {
        assertEquals(NotificationTarget.User(1L), parseNotificationTarget("pixiv://user/1"))
        assertEquals(NotificationTarget.Illust(2L), parseNotificationTarget("pixiv://illust/2"))
        assertEquals(NotificationTarget.Novel(3L), parseNotificationTarget("pixiv://novel/3"))
    }

    @Test
    fun `带查询参数可解析`() {
        assertEquals(
            NotificationTarget.Illust(42L),
            parseNotificationTarget("pixiv://illusts/42?title=abc"),
        )
    }

    @Test
    fun `片段不影响作品编号`() {
        assertEquals(NotificationTarget.Novel(12L), parseNotificationTarget("pixiv://novels/12#chapter"))
    }

    @Test
    fun `未知类型与非法 id 返回 Unknown`() {
        assertEquals(NotificationTarget.Unknown, parseNotificationTarget("pixiv://users/0"))
        assertEquals(NotificationTarget.Unknown, parseNotificationTarget("pixiv://illust/-1"))
        assertEquals(NotificationTarget.Unknown, parseNotificationTarget("pixiv://stamps/3"))
        assertEquals(NotificationTarget.Unknown, parseNotificationTarget("pixiv://users/abc"))
        assertEquals(NotificationTarget.Unknown, parseNotificationTarget("pixiv://users"))
    }
}
