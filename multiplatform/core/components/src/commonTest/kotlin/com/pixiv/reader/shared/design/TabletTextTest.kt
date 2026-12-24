package com.pixiv.reader.shared.design

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import kotlin.test.Test
import kotlin.test.assertEquals

class TabletTextTest {
    @Test fun supplementaryHanKeepsSurrogatePairsAndSkipsEmoji() {
        val source = AnnotatedString("A𠮷🙂简體あ𠮷Z")
        val result = source.withCjk(FontFamily.SansSerif)
        assertEquals(source.text, result.text)
        assertEquals(listOf("𠮷", "简體あ𠮷"), result.spanStyles.map { source.text.substring(it.start, it.end) })
    }
}
