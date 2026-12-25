package com.pixiv.reader.feature.comic.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ComicUiUtilTest {
    @Test fun bannerOnlyAcceptsOfficialWorkDestinations() {
        assertEquals(42L, parseComicWorkId("/works/42"))
        assertEquals(42L, parseComicWorkId("https://comic.pixiv.net/works/42/?from=top#info"))
        for (url in listOf(
            null, "", "/works/0", "/works/-1", "/works/999999999999999999999", "/events/1?to=/works/42",
            "/works/42/stories/1", "http://comic.pixiv.net/works/42", "https://different.test/works/42",
        )) assertNull(parseComicWorkId(url))
    }
}
