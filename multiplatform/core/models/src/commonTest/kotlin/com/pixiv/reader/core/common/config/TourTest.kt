package com.pixiv.reader.core.common.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TourTest {
    @Test fun detailFollowsMainWhileLocalHintsRemainIndependent() {
        val old = setOf("future")
        assertFalse(Tour.MAIN.visible(old, signedIn = false))
        assertTrue(Tour.MAIN.visible(old))
        assertFalse(Tour.ILLUST.visible(old))
        val ready = Tour.MAIN.complete(old)
        assertFalse(Tour.NOVEL.visible(ready, signedIn = false))
        assertTrue(Tour.ILLUST.visible(ready))
        assertTrue(Tour.NOVEL.visible(ready))
        assertTrue(Tour.VIEWER.visible(old, signedIn = false))
        assertTrue(Tour.READER.visible(old, signedIn = false))
        val complete = Tour.entries.fold(ready) { state, tour -> tour.complete(state) }
        assertTrue(Tour.entries.none { it.visible(complete) })
        assertEquals(old, Tour.replay(complete))
    }
}
