package com.pixiv.reader.core.common.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IllustFileNameTemplateTest {

    @Test
    fun `默认模板渲染完整字段与真实扩展名`() {
        val name = renderIllustFileName(
            template = IllustFileNameTemplate.DEFAULT,
            title = "晴空/插画",
            author = "画师A",
            authorId = 9527L,
            id = 123456L,
            pageIndex = 0,
            pageCount = 1,
            publishDate = "2026-05-01T10:00:00+09:00",
            favoriteCount = 8888,
            extension = "png",
        )
        assertEquals("晴空_插画_123456_p1.png", name)
    }

    @Test
    fun `多页作品模板缺少 page 占位符时自动补页码防覆盖`() {
        val p1 = renderIllustFileName(
            template = "{author}_{title}_{id}",
            title = "合集",
            author = "作者",
            authorId = 42L,
            id = 999L,
            pageIndex = 0,
            pageCount = 3,
            extension = "jpg",
        )
        val p2 = renderIllustFileName(
            template = "{author}_{title}_{id}",
            title = "合集",
            author = "作者",
            authorId = 42L,
            id = 999L,
            pageIndex = 1,
            pageCount = 3,
            extension = "jpg",
        )
        assertEquals("作者_合集_999_p1.jpg", p1)
        assertEquals("作者_合集_999_p2.jpg", p2)
    }

    @Test
    fun `长标题截断后仍保留作品与页码唯一后缀`() {
        val title = "长标题".repeat(40)
        val pageOne = renderIllustFileBaseName(
            template = IllustFileNameTemplate.DEFAULT,
            title = title,
            author = null,
            authorId = null,
            id = 123456L,
            pageIndex = 0,
            pageCount = 2,
        )
        val pageTwo = renderIllustFileBaseName(
            template = IllustFileNameTemplate.DEFAULT,
            title = title,
            author = null,
            authorId = null,
            id = 123456L,
            pageIndex = 1,
            pageCount = 2,
        )

        assertTrue(pageOne.length <= 80)
        assertTrue(pageTwo.length <= 80)
        assertTrue(pageOne.endsWith("_123456_p1"))
        assertTrue(pageTwo.endsWith("_123456_p2"))
        assertFalse(pageOne == pageTwo)
    }

    @Test
    fun `空模板或非法字符安全回退并清洗`() {
        val name = renderIllustFileName(
            template = "   ",
            title = "..secret:name",
            author = null,
            authorId = null,
            id = 77L,
            pageIndex = 2,
            pageCount = 5,
            extension = "png",
        )
        assertFalse(name.contains(".."))
        assertFalse(name.contains(':'))
        assertEquals("_secret_name_77_p3.png", name)
    }

    @Test
    fun `画师子目录清洗非法字符并避免重名与路径穿越`() {
        assertEquals("画师_A_9527", renderIllustAuthorFolder("画师/A", 9527L))
        assertEquals("user_9527", renderIllustAuthorFolder("   ", 9527L))
        assertEquals("unknown", renderIllustAuthorFolder(null, null))
        val traversal = renderIllustAuthorFolder("../evil", 10L)
        assertFalse(traversal.contains(".."))
        assertFalse(traversal.contains('/'))
    }

    @Test
    fun `扩展名与 MIME 类型推断正确`() {
        assertEquals("png", inferImageExtension("https://i.pximg.net/img-original/img/123_p0.png?foo=1"))
        assertEquals("jpg", inferImageExtension("https://i.pximg.net/img-original/img/123_p0.JPEG"))
        assertEquals("jpg", inferImageExtension("https://i.pximg.net/img-original/img/no_ext"))
        assertEquals("image/png", imageMimeTypeForExtension("png"))
        assertEquals("image/jpeg", imageMimeTypeForExtension("jpg"))
    }
}
