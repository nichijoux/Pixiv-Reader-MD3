package com.pixiv.reader.core.common.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PixivUrlParserTest {
    @Test fun clipboardHistoryComparesParsedTargetsInsteadOfSourceText() = kotlinx.coroutines.runBlocking {
        val history = ClipboardLinks()
        suspend fun accept(text: String) = history.prompt({ true }, { PixivUrlParser.parse(text) }) { false }
        assertEquals(PixivLink(PixivLinkType.ILLUST, 42), accept("作品 https://www.pixiv.net/i/42"))
        assertNull(accept("pixiv://illust/42"))
        assertNull(accept("https://www.pixiv.net/artworks/42?ref=other"))
        assertEquals(PixivLink(PixivLinkType.NOVEL, 42), accept("pixiv://novel/42"))
    }

    @Test fun routeParsingSkipsMalformedTargetsAndNeverTreatsLoginAsContent() {
        val links = "pixiv://account/login?code=fixture pixiv://reader/-1 pixiv://reader/42 pixiv://illust/77"
        assertEquals(OpenTarget.Reader(42), PixivUrlParser.target(links))
        assertEquals(PixivLink(PixivLinkType.ILLUST, 77), PixivUrlParser.parse(links))
        assertEquals(OpenTarget.Downloads, PixivUrlParser.target("pixiv://downloads"))
        assertEquals(OpenTarget.Downloads, PixivUrlParser.target("pixiv://downloads/ pixiv://illust/77"))
        assertEquals(PixivLink(PixivLinkType.MANGA_SERIES, 7), PixivUrlParser.target("pixiv://manga_series/7"))
        assertEquals(PixivLink(PixivLinkType.TAG, 0, "C++ / 星"),
            PixivUrlParser.target("pixiv://tag/C+%2B%20%2F%20%E6%98%9F"))
        for (address in listOf("pixiv://account/login?code=fixture", "pixiv://a@reader/1",
            "pixiv://reader/1?source=file", "pixiv://downloads/1", "pixiv://downloads?id=1",
            "pixiv://downloads#section", "pixiv://a@downloads", "pixiv://tag/%00", "pixiv://tag/%FF",
            "pixiv://reader/0", "pixiv://reader/9223372036854775808", "pixiv://unknown/3")) {
            assertNull(PixivUrlParser.target(address))
        }
    }

    @Test
    fun tagPathKeepsPlusSigns() {
        assertEquals("C++", PixivUrlParser.parse("https://www.pixiv.net/tags/C+%2B/artworks")?.tag)
    }

    @Test
    fun `小说详情链接带页码`() {
        assertEquals(
            PixivLink(PixivLinkType.NOVEL, 22721650L),
            PixivUrlParser.parse("https://www.pixiv.net/novel/show.php?id=22721650#3"),
        )
    }

    @Test
    fun `小说详情链接 id 非首个参数`() {
        assertEquals(
            PixivLink(PixivLinkType.NOVEL, 22721650L),
            PixivUrlParser.parse("https://www.pixiv.net/novel/show.php?lang=zh&id=22721650"),
        )
    }

    @Test
    fun `小说详情链接无 www`() {
        assertEquals(
            PixivLink(PixivLinkType.NOVEL, 123456L),
            PixivUrlParser.parse("http://pixiv.net/novel/show.php?id=123456"),
        )
    }

    @Test
    fun `小说系列链接`() {
        assertEquals(
            PixivLink(PixivLinkType.SERIES, 1342417L),
            PixivUrlParser.parse("https://www.pixiv.net/novel/series/1342417"),
        )
    }

    @Test
    fun `插画链接`() {
        assertEquals(
            PixivLink(PixivLinkType.ILLUST, 120622017L),
            PixivUrlParser.parse("https://www.pixiv.net/artworks/120622017"),
        )
    }

    @Test
    fun `漫画链接解析为插画详情`() {
        assertEquals(
            PixivLink(PixivLinkType.ILLUST, 987654L),
            PixivUrlParser.parse("https://www.pixiv.net/manga/987654"),
        )
    }

    @Test
    fun `用户主页链接`() {
        assertEquals(
            PixivLink(PixivLinkType.USER, 11459631L),
            PixivUrlParser.parse("https://www.pixiv.net/users/11459631"),
        )
    }

    @Test
    fun `用户收藏页链接`() {
        assertEquals(
            PixivLink(PixivLinkType.USER, 11459631L),
            PixivUrlParser.parse("https://www.pixiv.net/user/11459631/illustrations"),
        )
    }

    @Test
    fun `链接混在普通文字中`() {
        assertEquals(
            PixivLink(PixivLinkType.ILLUST, 123L),
            PixivUrlParser.parse("我复制了 https://www.pixiv.net/artworks/123 这个链接，快看看"),
        )
    }

    @Test
    fun `多链接时取第一个`() {
        assertEquals(
            PixivLink(PixivLinkType.NOVEL, 111L),
            PixivUrlParser.parse("https://www.pixiv.net/novel/show.php?id=111 https://www.pixiv.net/artworks/222"),
        )
    }

    @Test
    fun `小说详情新式链接`() {
        assertEquals(
            PixivLink(PixivLinkType.NOVEL, 22721650L),
            PixivUrlParser.parse("https://www.pixiv.net/novel/22721650"),
        )
    }

    @Test
    fun `小说详情新式链接带页码`() {
        assertEquals(
            PixivLink(PixivLinkType.NOVEL, 22721650L),
            PixivUrlParser.parse("https://www.pixiv.net/novel/22721650#3"),
        )
    }

    @Test
    fun `插画短链 i 前缀`() {
        assertEquals(
            PixivLink(PixivLinkType.ILLUST, 120622017L),
            PixivUrlParser.parse("https://www.pixiv.net/i/120622017"),
        )
    }

    @Test
    fun `旧式 illust_id 链接`() {
        assertEquals(
            PixivLink(PixivLinkType.ILLUST, 123456L),
            PixivUrlParser.parse("https://www.pixiv.net/illust_id=123456"),
        )
    }

    @Test
    fun `旧式用户 member 链接`() {
        assertEquals(
            PixivLink(PixivLinkType.USER, 11459631L),
            PixivUrlParser.parse("https://www.pixiv.net/member.php?id=11459631"),
        )
    }

    @Test
    fun `新式小说链接与系列区分`() {
        assertEquals(
            PixivLink(PixivLinkType.SERIES, 1342417L),
            PixivUrlParser.parse("https://www.pixiv.net/novel/series/1342417"),
        )
        assertEquals(
            PixivLink(PixivLinkType.NOVEL, 555L),
            PixivUrlParser.parse("https://www.pixiv.net/novel/555"),
        )
    }

    @Test
    fun `普通文本返回 null`() {
        assertNull(PixivUrlParser.parse("hello world"))
    }

    @Test
    fun `非 pixiv 域名返回 null`() {
        assertNull(PixivUrlParser.parse("https://example.com/artworks/123"))
    }

    @Test
    fun `空文本返回 null`() {
        assertNull(PixivUrlParser.parse(""))
    }

    @Test
    fun `id 非数字返回 null`() {
        assertNull(PixivUrlParser.parse("https://www.pixiv.net/artworks/abc"))
    }

    @Test
    fun `纯数字输入解析为 ID`() {
        assertEquals(12345L, parseNumericId("12345"))
    }

    @Test
    fun `纯数字输入两侧空白被裁剪`() {
        assertEquals(123L, parseNumericId(" 123 "))
    }

    @Test
    fun `零与负数不算有效 ID`() {
        assertNull(parseNumericId("0"))
        assertNull(parseNumericId("-5"))
    }

    @Test
    fun `含非数字字符不算有效 ID`() {
        assertNull(parseNumericId("12a"))
    }

    @Test
    fun `空白输入返回 null`() {
        assertNull(parseNumericId("  "))
    }

    @Test
    fun `Long 溢出返回 null`() {
        assertNull(parseNumericId("99999999999999999999"))
    }

    @Test
    fun `touch 域名与 u 短链正常解析`() {
        assertEquals(
            PixivLink(PixivLinkType.ILLUST, 120622017L),
            PixivUrlParser.parse("https://touch.pixiv.net/artworks/120622017"),
        )
        assertEquals(
            PixivLink(PixivLinkType.USER, 11459631L),
            PixivUrlParser.parse("https://www.pixiv.net/u/11459631"),
        )
    }

    @Test
    fun `漫画系列链接不误解析为用户`() {
        assertEquals(
            PixivLink(PixivLinkType.MANGA_SERIES, 78901L),
            PixivUrlParser.parse("https://www.pixiv.net/user/11459631/series/78901"),
        )
    }

    @Test
    fun `标签链接正确解码`() {
        assertEquals(
            PixivLink(PixivLinkType.TAG, 0L, tag = "オリジナル"),
            PixivUrlParser.parse("https://www.pixiv.net/tags/%E3%82%AA%E3%83%AA%E3%82%B8%E3%83%8A%E3%83%AB/artworks"),
        )
    }

    @Test
    fun `文本中的 pixiv 深链可被识别`() {
        assertEquals(
            PixivLink(PixivLinkType.ILLUST, 555666L),
            PixivUrlParser.parse("打开 pixiv://illust/555666 查看"),
        )
    }
}
