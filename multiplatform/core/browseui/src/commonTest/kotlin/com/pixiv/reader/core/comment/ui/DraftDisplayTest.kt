package com.pixiv.reader.core.comment.ui

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DraftDisplayTest {
    @Test fun plainAndUnrecognizedTextPreserveEveryOffsetIncludingBounds() {
        for (raw in listOf("", "你好𠮷😊", "@someone", "mail@example.com", "(unknown)", "小".repeat(8_192))) {
            val display = DraftDisplay(raw, "user", SpanStyle())
            assertEquals(raw, display.text.text)
            assertTrue(display.icons.isEmpty())
            assertEquals(0, display.mentionEnd)
            for (i in -1..raw.length + 1) {
                assertEquals(i.coerceIn(0, raw.length), display.originalToTransformed(i))
                assertEquals(i.coerceIn(0, raw.length), display.transformedToOriginal(i))
                assertNull(display.blockAt(i, true))
            }
        }
    }

    @Test fun trimmedNameNeverSplitsACharacterAndStillSelectsTheEntireAddress() {
        val prefix = "一二三四五六七八九"
        val name = prefix + "𠮷明"
        val raw = "@$name "
        val display = DraftDisplay(raw + "(happy)🌊", name, SpanStyle())
        val shown = "\u2002@${prefix}…\u2002"
        assertEquals(shown + "　🌊", display.text.text)
        assertEquals(raw.length, display.transformedToOriginal(shown.length))
        assertEquals(raw.length + 7, display.transformedToOriginal(shown.length + 1))
        assertEquals(TextRange(0, raw.length), display.blockAt(raw.length, true))
        assertEquals(raw.length + 9, display.transformedToOriginal(Int.MAX_VALUE))
    }

    @Test fun pickerOrderAndRepeatedInlineEmotesPreserveUnrecognizedText() {
        val order = (101..108) + (201..209) + (301..310) + (401..408) + (501..503)
        assertEquals(order, PIXIV_EMOJI_TAGS.map(PIXIV_EMOJI_IDS::getValue))
        assertEquals("https://s.pximg.net/common/images/emoji/503.png", pixivEmojiUrl("star"))
        assertNull(pixivEmojiUrl("unknown"))
        val (text, items) = buildEmojiAnnotatedString("𠮷(normal)(unknown)(normal)(star)(A)")
        assertEquals("𠮷◼(unknown)◼◼(A)", text.text)
        assertEquals(listOf("emoji_101", "emoji_503"), items.keys.toList())
        assertEquals("无表情 🌊", buildEmojiAnnotatedString("无表情 🌊").first.text)
    }

    @Test fun mapsAdjacentEmotesAndMentionWithoutLosingCursorOrUnicode() {
        val prefix = "@青 空 "
        val tail = "日🌊(not_an_emote)"
        val draft = prefix + "(happy)(normal)" + tail
        val display = DraftDisplay(draft, "青 空", SpanStyle())
        val chip = "\u2002@青 空\u2002"
        assertEquals(chip + "　　" + tail, display.text.text)
        assertEquals(mapOf(chip.length to "happy", chip.length + 1 to "normal"), display.icons)
        assertEquals(0, display.transformedToOriginal(0))
        assertEquals(chip.length, display.originalToTransformed(prefix.length))
        assertEquals(TextRange(0, prefix.length), display.blockAt(prefix.length, true))
        assertEquals(TextRange(prefix.length, prefix.length + 7), display.blockAt(prefix.length, false))
        for (visual in chip.length..display.text.length) {
            assertEquals(visual, display.originalToTransformed(display.transformedToOriginal(visual)))
        }
        for (i in 0 until draft.length) {
            assertTrue(display.originalToTransformed(i) <= display.originalToTransformed(i + 1))
        }
        assertEquals(draft.length, display.transformedToOriginal(display.text.length))
        assertNull(display.blockAt(draft.length, true))
    }

    @Test fun ellipsizedNameKeepsTheFullReplyAddress() {
        val user = "青空の下を歩く小さな旅人"
        val raw = "@$user "
        val display = DraftDisplay(raw, user, SpanStyle())
        assertTrue(display.text.text.contains("…"))
        assertEquals(raw.length, display.transformedToOriginal(display.mentionEnd))
        assertEquals(TextRange(0, raw.length), display.blockAt(raw.length, true))
    }

    @Test fun insertsAtSelectionAndDeletesTheWholeEmoteWithOneBackspace() {
        val handle = ComposeCommentEditor()
        handle.field = TextFieldValue("前替换后", TextRange(1, 3))
        assertNull(handle.insertEmote("undefined_tag"))
        assertEquals("前(happy)后", handle.insertEmote("happy"))
        assertEquals(8, handle.field.selection.end)
        val display = DraftDisplay(handle.field.text, null, SpanStyle())
        val block = requireNotNull(display.blockAt(handle.field.selection.end, true))
        assertEquals("前后", handle.replace(block, ""))
        assertEquals(TextRange(1), handle.field.selection)
        assertEquals("", DraftDisplay("", null, SpanStyle()).text.text)
    }
}
