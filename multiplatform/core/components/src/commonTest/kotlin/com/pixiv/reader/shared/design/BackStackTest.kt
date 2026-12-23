package com.pixiv.reader.shared.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackStackTest {
    @Test fun innermostFirst() {
        val stack = BackStack()
        var seen = ""
        val remove = stack.register { seen += "A"; true }
        val pop = stack.register { seen += "B"; true }
        stack.register { false }
        assertTrue(stack.back())
        pop()
        assertTrue(stack.back())
        remove()
        assertFalse(stack.back())
        assertEquals("BA", seen)
    }
}
