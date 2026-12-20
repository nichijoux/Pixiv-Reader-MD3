package com.pixiv.reader.core.common.filter

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentSpamFilterTest {

    @Test
    fun `built-in spam filter catches promo links ads and repeated char spam`() {
        val matches = CommentSpamFilter.compile(true, emptyList())
        assertTrue(matches("看更多作品 https://t.me/spam123"))
        assertTrue(matches("免费领取全套资源 加微信 abc"))
        assertTrue(matches("wwwwwwwwwwwwwwwwwwww"))
        assertFalse(matches("画得真好看！太喜欢这个配色了"))
        assertFalse(CommentSpamFilter.compile(false, emptyList())("https://example.com"))
    }

    @Test
    fun `compiled rules preserve matching semantics across repeated comments`() {
        val matches = CommentSpamFilter.compile(
            filterSpam = true,
            customRules = listOf("  Spoiler  ", " ", "", "//", "/[invalid/", """/qq\s*\d{6,}/"""),
        )

        repeat(3) {
            assertTrue(matches("contains SPOILER"))
            assertTrue(matches("Contact QQ 123456789"))
            assertTrue(matches("contains /[invalid/"))
            assertTrue(matches("contains //"))
            assertTrue(matches("https://example.com"))
            assertFalse(matches("[invalid"))
            assertFalse(matches("普通评论"))
            assertFalse(matches("   "))
            assertFalse(matches(null))
        }
    }

    @Test
    fun `compiled matcher keeps a snapshot when source rules change`() {
        val rules = mutableListOf("spoiler")
        val matches = CommentSpamFilter.compile(filterSpam = false, customRules = rules)
        rules.clear()
        rules.add("ordinary")

        assertTrue(matches("SPOILER"))
        assertFalse(matches("ordinary"))
        assertFalse(matches("https://example.com"))
        assertFalse(CommentSpamFilter.compile(false, listOf("", "  "))("ordinary"))
    }

    @Test
    fun `custom keyword and regex rules match safely including invalid regex fallback`() {
        val matches = CommentSpamFilter.compile(false, listOf("剧透", """/qq\s*\d{6,}/""", "/[invalid/"))
        assertTrue(matches("这是剧透内容"))
        assertTrue(matches("Contact QQ 123456789"))
        // 非法正则自动降级纯文本，不抛异常
        assertTrue(matches("contains /[invalid/"))
        assertFalse(matches("正常评论"))
        assertFalse(CommentSpamFilter.compile(true, listOf("test"))(""))
    }
}
