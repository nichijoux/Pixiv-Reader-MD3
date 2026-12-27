package com.pixiv.reader.feature.fanbox.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class FanboxLinksTest {
    @Test fun opensOnlyStandardHttpsFanboxOriginsInternally() {
        val inside = listOf("https://fanbox.cc/@artist", "https://Artist.FANBOX.cc:443/posts/8?name=%E6%B5%B7")
        val outside = listOf("http://example.org/path", "https://fanbox.cc.example.org/", "https://notfanbox.cc/")
        val ignored = listOf(
            "https://fanbox.cc:8443/posts/8", "http://artist.fanbox.cc/", "https://user@fanbox.cc/",
            "https://@fanbox.cc/", "https:///fanbox.cc", "https://bad host/", "//fanbox.cc/", "file:///post",
            "https://fanbox.cc\\@example.org/", "https://%66anbox.cc/", "https://fanbox.cc:bad/",
        )
        val web = mutableListOf<Pair<String, String>>()
        val external = mutableListOf<String>()
        for (url in inside + outside + ignored) {
            openFanboxLink(url, "图集", { link, title -> web += link to title }, { external += it })
        }
        assertEquals(inside.map { it to "图集" }, web)
        assertEquals(outside, external)
    }
}
