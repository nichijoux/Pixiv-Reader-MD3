package com.pixiv.reader.core.ui.component.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VolumeKeyDispatcherTest {
    @Test
    fun onlyTopmostActivePageConsumesAndDisposalRestoresSystemKeys() {
        val keys = VolumeKeyDispatcher()
        val turns = mutableListOf<String>()
        assertFalse(keys.dispatch(forward = true))
        val removeReader = keys.register { turns += "reader:$it" }
        val removeViewer = keys.register { turns += "viewer:$it" }
        assertTrue(keys.dispatch(forward = true))
        removeViewer()
        assertTrue(keys.dispatch(forward = false))
        removeReader()
        assertFalse(keys.dispatch(forward = true))
        assertEquals(listOf("viewer:true", "reader:false"), turns)
    }
}
