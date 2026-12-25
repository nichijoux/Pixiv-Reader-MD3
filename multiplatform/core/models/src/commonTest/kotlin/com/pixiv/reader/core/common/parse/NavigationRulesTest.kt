package com.pixiv.reader.core.common.parse

import kotlin.test.Test
import kotlin.test.assertEquals

class NavigationRulesTest {
    @Test fun searchAndExternalPageRespectRootPriority() {
        assertEquals(BackStep.CLOSE_SEARCH, backStep(true, search = true, home = true))
        assertEquals(BackStep.POP, backStep(true, search = true, searchFromPage = true))
        assertEquals(BackStep.CLOSE_SEARCH, backStep(false, search = true, searchFromPage = true))
        assertEquals(BackStep.POP, backStep(true, home = true))
        assertEquals(BackStep.HOME, backStep(false, home = true))
        assertEquals(BackStep.EXIT_GUEST, backStep(false, guest = true))
        assertEquals(BackStep.STAY, backStep(false))
    }

    @Test fun onlyOnlineChaptersReplaceAndSameIdsOfDifferentKindsDoNotPop() {
        val reader = OpenTarget.Reader(3)
        val novel = PixivLink(PixivLinkType.NOVEL, 3)
        val image = PixivLink(PixivLinkType.ILLUST, 3)
        assertEquals(BookStep.RETURN, bookStep(reader, novel, novel))
        assertEquals(BookStep.RETURN, bookStep(novel, reader, reader))
        assertEquals(BookStep.OPEN, bookStep(reader, image, image))
        assertEquals(BookStep.OPEN, bookStep(null, reader, reader))
        assertEquals(BookStep.REPLACE, bookStep(reader, novel, OpenTarget.Reader(4)))
        assertEquals(BookStep.STAY, bookStep(reader, novel, reader))
    }
}
