package com.pixiv.reader.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TabletCommandsTest {
    @Test fun onlyLocalCommandsRemainForOfflineUsers() {
        val targets = CommandTarget.entries
        assertTrue(targets.all { it.available(true) })
        assertEquals(targets.size, targets.map { it.actionId }.distinct().size)
        assertEquals(listOf("cmd_downloads", "cmd_read_later", "cmd_history", "cmd_blocked"),
            targets.filter { it.available(false) }.map { it.actionId })
    }
}
