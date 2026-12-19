package com.pixiv.reader.core.novel

import com.pixiv.reader.core.novel.util.ChineseScriptConverter.toSimplified
import com.pixiv.reader.core.novel.util.ChineseScriptConverter.toTraditional
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ChineseScriptConverterTest {
    @Test
    fun phrasesTakePriorityOverIndividualCharactersInBothDirections() {
        val simplified = "皇后以后，头发与发展。面条和面粉，干部与干扰，原著与看着。"
        val traditional = "皇后以後，頭髮與發展。麪條和麪粉，幹部與干擾，原著與看着。"
        assertEquals(traditional, toTraditional(simplified))
        assertEquals(simplified, toSimplified(traditional))
        assertEquals("里里发发", toSimplified("裏裡髮發"))
    }

    @Test
    fun longestMatchWinsAndSingleCharactersUseTheFirstCandidate() {
        val simplified = "小说里的银发少女，散发着清香。披头散发，一发千钧，干活。"
        val traditional = "小說裏的銀髮少女，散發着清香。披頭散髮，一髮千鈞，幹活。"
        assertEquals(traditional, toTraditional(simplified))
        assertEquals(simplified, toSimplified(traditional))
        assertEquals("發，裏，幹", toTraditional("发，里，干"))
        assertEquals("乾隆，乾坤，干净", toSimplified("乾隆，乾坤，乾淨"))
        assertEquals("傅里葉、方便麪", toTraditional("傅里叶、方便面"))
    }

    @Test
    fun longParagraphDoesNotSplitNamesAtTheCommandLineBufferBoundary() {
        val prefix = "x".repeat(1024 * 1024 - 58)
        val text = prefix + "夏川里美" + "汉".repeat(180)
        assertEquals("夏川里美" + "漢".repeat(180), toTraditional(text).substring(prefix.length))
    }

    @Test
    fun normalizesCompatibilityFormsAndKeepsCompleteDescriptionSequences() {
        assertEquals("豈更說年麗", toTraditional("豈更說年丽"))
        assertEquals("岂更说年丽", toSimplified("豈更說年丽"))
        assertEquals("⿰头发，⿰⿱头发汉，⿰發", toTraditional("⿰头发，⿰⿱头发汉，⿰发"))
        assertEquals("㑮", toSimplified("㑮"))
    }

    @Test
    fun preservesUnmappedTextAndHandlesSupplementaryCharacters() {
        val original = "📚 𠮷 かな\r\nABC 123\u0000 👩🏽‍💻"
        assertSame(original, toTraditional(original))
        assertSame(original, toSimplified(original))
        assertEquals("", toTraditional(""))
        val simplified = "𬘓汉字$original\n读书".repeat(2000)
        val traditional = "紃漢字$original\n讀書".repeat(2000)
        assertEquals(traditional, toTraditional(simplified))
        assertEquals(simplified, toSimplified(traditional))
    }
}
