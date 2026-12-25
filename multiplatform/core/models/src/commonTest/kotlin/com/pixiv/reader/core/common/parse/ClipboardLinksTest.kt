package com.pixiv.reader.core.common.parse

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ClipboardLinksTest {
    @Test fun disabledNeverReadsAndStaleNotificationsCannotOpen() = runTest {
        val links = ClipboardLinks()
        val first = PixivLink(PixivLinkType.ILLUST, 42)
        var reads = 0
        var enabled = false
        suspend fun read(value: PixivLink) = links.prompt({ enabled }, { reads++; value }) { false }
        assertNull(read(first))
        assertEquals(0, reads)
        enabled = true
        assertEquals(first, read(first))
        assertTrue(links.canOpen(first, true, false))
        assertFalse(links.canOpen(first, false, false))
        assertFalse(links.canOpen(first, true, true))
        assertNull(read(first.copy()))
        val other = PixivLink(PixivLinkType.NOVEL, 42)
        assertEquals(other, read(other))
        assertFalse(links.canOpen(first, true, false))
        assertNull(ClipboardLinks(links.last).prompt({ true }, { other }) { false })
    }

    @Test fun focusLossDuringReadDoesNotConsumeAndCurrentPageIsNotPrompted() = runTest {
        val links = ClipboardLinks()
        val target = PixivLink(PixivLinkType.USER, 7)
        var focus = true
        assertNull(links.prompt({ focus }, { focus = false; target }) { false })
        assertNull(links.last)
        assertNull(links.prompt({ true }, { target }) { it == target })
        assertNull(links.prompt({ true }, { target }) { false })
    }
}
