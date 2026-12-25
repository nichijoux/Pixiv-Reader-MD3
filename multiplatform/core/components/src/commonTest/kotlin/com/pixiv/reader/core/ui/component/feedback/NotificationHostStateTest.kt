package com.pixiv.reader.core.ui.component.feedback

import com.pixiv.reader.core.common.MessageType
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class NotificationHostStateTest {
    @Test fun translatedEventsDeduplicateOnlyEquivalentMessagesAndDropOldCallbacks() {
        val state = NotificationHostState()
        var calls = 0
        state.show("x", MessageType.INFO.toNotificationType(), "open") { calls += 10 }
        val stale = state.items.value.single().id
        state.show("x", MessageType.INFO.toNotificationType(), "open") { calls++ }
        state.show("x", MessageType.ERROR.toNotificationType())
        state.show("x", MessageType.SUCCESS.toNotificationType())
        assertEquals(listOf(NotificationType.Success, NotificationType.Error, NotificationType.Info),
            state.items.value.map { it.type })
        state.performAction(stale)
        state.performAction(state.items.value.last().id)
        assertEquals(1, calls)
        assertEquals(2, state.items.value.size)
    }

    @Test
    fun exitingNotificationCannotRepeatUndo() {
        val state = NotificationHostState()
        var count = 0
        state.show("deleted", actionText = "undo") { count++ }
        val id = state.items.value.single().id
        repeat(2) { state.performAction(id) }
        assertEquals(1, count)
        assertTrue(state.items.value.isEmpty())
    }

    @Test
    fun `新通知插入栈顶且最多保留 MAX_VISIBLE 条`() {
        val state = NotificationHostState()

        state.show("one")
        state.show("two")
        state.show("three")
        assertEquals(listOf("three", "two", "one"), state.items.value.map { it.text })

        state.show("four")
        assertEquals(listOf("four", "three", "two"), state.items.value.map { it.text })
    }

    @Test
    fun `相同文案类型与动作的活跃通知合并置顶并刷新 id`() {
        val state = NotificationHostState()

        state.show("dup", type = NotificationType.Info, actionText = "Open")
        val firstId = state.items.value.single().id
        state.show("other", type = NotificationType.Success)

        state.show("dup", type = NotificationType.Info, actionText = "Open")
        val items = state.items.value
        assertEquals(listOf("dup", "other"), items.map { it.text })
        assertNotEquals(firstId, items.first().id)

        state.show("dup", type = NotificationType.Error, actionText = "Open")
        assertEquals(3, state.items.value.size)
        assertEquals(NotificationType.Error, state.items.value.first().type)
    }

    @Test
    fun `按 id 关闭仅移除目标通知并保留其余栈条目`() {
        val state = NotificationHostState()

        state.show("first")
        state.show("second")
        state.show("third")

        val secondId = state.items.value[1].id
        state.dismiss(secondId)
        assertEquals(listOf("third", "first"), state.items.value.map { it.text })

        state.dismiss(-999L)
        assertEquals(listOf("third", "first"), state.items.value.map { it.text })
    }

    @Test
    fun `无参 dismiss 清空全部活跃通知`() {
        val state = NotificationHostState()

        state.show("a")
        state.show("b")
        assertEquals(2, state.items.value.size)

        state.dismiss()
        assertTrue(state.items.value.isEmpty())
    }
}
