package com.pixiv.reader.core.network.translate

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextTranslatorTest {

    @Test
    fun `parseGoogleTranslateJson joins multi-sentence segments`() {
        val raw = """[[["你好，世界。","Hello, world.",null,null,1],["第二句。","Second sentence.",null,null,1]],null,"en"]"""
        assertEquals("你好，世界。第二句。", TextTranslator.parseGoogleTranslateJson(raw))
    }

    @Test
    fun `parseGoogleTranslateJson returns null for invalid json`() {
        assertNull(TextTranslator.parseGoogleTranslateJson("not json"))
        assertNull(TextTranslator.parseGoogleTranslateJson("[]"))
    }

    @Test
    fun `targetLangForLocale distinguishes simplified traditional and english`() {
        assertEquals("zh-CN", TextTranslator.targetLangForLocale(Locale.SIMPLIFIED_CHINESE))
        assertEquals("zh-TW", TextTranslator.targetLangForLocale(Locale.TRADITIONAL_CHINESE))
        assertEquals("en", TextTranslator.targetLangForLocale(Locale.US))
    }

    @Test
    fun `webTranslateUrl encodes query text`() {
        val url = TextTranslator.webTranslateUrl("こんにちは", "zh-CN")
        assertTrue(url.startsWith("https://translate.google.com/?sl=auto&tl=zh-CN&text="))
    }
}
