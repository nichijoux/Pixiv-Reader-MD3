package com.pixiv.reader.core.ui.component.text

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [parseCaptionHtml] 解析器单测：换行 / 样式 / pixiv 深链注解 / 危险标签丢弃。 */
class HtmlCaptionTextTest {

    private val linkColor = Color(0xFF1976D2)

    @Test
    fun `用户示例 HTML 无标签残留且有换行`() {
        val html = "<strong><a href=\"pixiv://illusts/149009962\">制作精良</a></strong><br/><br/>一位制作精良<br/>正文"
        val parsed = parseCaptionHtml(html, linkColor)
        assertFalse(parsed.text.contains('<'))
        assertFalse(parsed.text.contains("href"))
        assertTrue(parsed.text.contains("一位制作精良"))
        assertTrue(parsed.text.contains("\n\n"))
        assertTrue(parsed.text.trimEnd().endsWith("正文"))
    }

    @Test
    fun `br 单换行与连续 br 空行`() {
        assertEquals("a\nb", parseCaptionHtml("a<br/>b", linkColor).text)
        assertEquals("a\n\nb", parseCaptionHtml("a<br/><br/>b", linkColor).text)
        // 三个及以上 br 压缩为两个
        assertEquals("a\n\nb", parseCaptionHtml("a<br/><br/><br/>b", linkColor).text)
    }

    @Test
    fun `pixiv 深链注解可查`() {
        val parsed = parseCaptionHtml("<a href=\"pixiv://illusts/123\">作品</a>", linkColor)
        val link = parsed.getLinkAnnotations(0, 2).firstOrNull()?.item as? LinkAnnotation.Clickable
        assertEquals("illusts:123", link?.tag)
    }

    @Test
    fun `novels 与 users 深链注解`() {
        val novel = parseCaptionHtml("<a href=\"pixiv://novels/456\">小说</a>", linkColor)
        assertEquals("novels:456", (novel.getLinkAnnotations(0, 2).firstOrNull()?.item as? LinkAnnotation.Clickable)?.tag)
        val user = parseCaptionHtml("<a href=\"pixiv://users/789\">作者</a>", linkColor)
        assertEquals("users:789", (user.getLinkAnnotations(0, 2).firstOrNull()?.item as? LinkAnnotation.Clickable)?.tag)
    }

    @Test
    fun `内链与外链分别交给宿主且非法目标不跳转`() {
        val opened = mutableListOf<String>()
        val url = "https://example.invalid/?ref=pixiv://users/5"
        val caption = parseCaptionHtml(
            """<a href="pixiv://novels/8?x=1">小说</a><a href="$url">外链</a>""" +
                """<a href="pixiv://illusts/0">未知</a><a href="pixiv://users/4x">无效</a>""",
            linkColor, onLinkClick = { opened += "internal/$it" }, onUrlClick = { opened += "host/$it" },
        )
        val links = caption.getLinkAnnotations(0, caption.length)
        assertEquals(2, links.size)
        links.forEach { it.item.linkInteractionListener?.onClick(it.item) }
        assertEquals(listOf("internal/novels:8", "host/$url"), opened)
        assertEquals("小说外链未知无效", caption.text)
    }

    @Test
    fun `http 与 https 锚点链接转为 Url 注解`() {
        val httpsParsed = parseCaptionHtml("<a href=\"https://example.com/a?x=1\">外部</a>", linkColor)
        assertEquals("外部", httpsParsed.text)
        val httpsLink = httpsParsed.getLinkAnnotations(0, 2).firstOrNull()?.item as? LinkAnnotation.Url
        assertEquals("https://example.com/a?x=1", httpsLink?.url)

        val httpParsed = parseCaptionHtml("<a href=\"http://example.org\">官网</a>", linkColor)
        val httpLink = httpParsed.getLinkAnnotations(0, 2).firstOrNull()?.item as? LinkAnnotation.Url
        assertEquals("http://example.org", httpLink?.url)
    }

    @Test
    fun `Pixiv jump 中转链接解包为真实 http 链接`() {
        val parsed = parseCaptionHtml(
            "<a href=\"/jump.php?https%3A%2F%2Fx.com%2Fpixiv\">X 主页</a>",
            linkColor,
        )
        val link = parsed.getLinkAnnotations(0, 4).firstOrNull()?.item as? LinkAnnotation.Url
        assertEquals("https://x.com/pixiv", link?.url)

        val withUrlParam = parseCaptionHtml(
            "<a href=\"https://www.pixiv.net/jump.php?url=https%3A%2F%2Fexample.com%2Fwork\">作品页</a>",
            linkColor,
        )
        val link2 = withUrlParam.getLinkAnnotations(0, 3).firstOrNull()?.item as? LinkAnnotation.Url
        assertEquals("https://example.com/work", link2?.url)
    }

    @Test
    fun `纯文本 http 链接自动识别且去掉尾部标点`() {
        val parsed = parseCaptionHtml("欢迎访问 https://example.com/path，以及 http://test.org/a。", linkColor)
        val links = parsed.getLinkAnnotations(0, parsed.length).mapNotNull { it.item as? LinkAnnotation.Url }
        assertEquals(listOf("https://example.com/path", "http://test.org/a"), links.map { it.url })
    }

    @Test
    fun `纯文字和内联文本的空白与网址范围一致`() {
        val text = "清晨\r\n  海岸\u00a0\t灯塔\u200b https://example.com/sea。"
        val plain = parseCaptionHtml(text, linkColor)
        val inline = parseCaptionHtml("<span>$text</span>", linkColor)
        assertEquals("清晨 海岸 灯塔 https://example.com/sea。", plain.text)
        assertEquals(inline, plain)
        assertEquals("风 & 海", parseCaptionHtml("风 &amp; 海", linkColor).text)
    }

    @Test
    fun `危险协议链接保留文字无注解`() {
        val parsed = parseCaptionHtml("<a href=\"javascript:alert(1)\">危险</a>", linkColor)
        assertEquals("危险", parsed.text)
        assertTrue(parsed.getLinkAnnotations(0, 2).isEmpty())
    }

    @Test
    fun `strong 与 u 样式覆盖文本`() {
        val parsed = parseCaptionHtml("<strong>加粗</strong> 和 <u>下划线</u>", linkColor)
        val boldSpan = parsed.spanStyles.firstOrNull { it.item.fontWeight == FontWeight.Bold }
        assertEquals("加粗", parsed.text.substring(boldSpan?.start ?: 0, boldSpan?.end ?: 0))
        val underlineSpan = parsed.spanStyles.firstOrNull {
            it.item.textDecoration == TextDecoration.Underline
        }
        assertEquals("下划线", parsed.text.substring(underlineSpan?.start ?: 0, underlineSpan?.end ?: 0))
    }

    @Test
    fun `script 与 img 丢弃`() {
        val html = "<script>alert(1)</script>正文<img src=\"https://i.pximg.net/x.png\"/>结束"
        val parsed = parseCaptionHtml(html, linkColor)
        assertFalse(parsed.text.contains("alert"))
        assertFalse(parsed.text.contains("pximg"))
        assertTrue(parsed.text.contains("正文"))
        assertTrue(parsed.text.contains("结束"))
    }

    @Test
    fun `空白与空输入`() {
        assertEquals("", parseCaptionHtml("", linkColor).text)
        assertEquals("", parseCaptionHtml("   ", linkColor).text)
        assertEquals("你好 世界", parseCaptionHtml("你好\n世界", linkColor).text.replace("\n", " "))
    }

    @Test
    fun `块级标签前后换行`() {
        val parsed = parseCaptionHtml("<p>段落一</p><p>段落二</p>", linkColor)
        assertTrue(parsed.text.contains("段落一\n\n段落二"))
    }
}
