package com.pixiv.reader.feature.reader

import androidx.compose.ui.text.TextStyle
import com.pixiv.reader.feature.reader.state.PageElement
import com.pixiv.reader.feature.reader.ui.ScrollItem
import com.pixiv.reader.feature.reader.ui.buildScrollItems
import com.pixiv.reader.feature.reader.ui.scrollIndexForChar
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderScrollItemsTest {

    private fun line(text: String, start: Int, end: Int) =
        PageElement.TextLine(
            text = text,
            style = TextStyle(),
            startChar = start,
            endChar = end,
            heightPx = 1,
        )

    @Test
    fun `文本行锚点取自身字符区间并推进游标`() {
        val items = buildScrollItems(
            listOf(line("第一行", 0, 4), line("第二行", 4, 10)),
        )
        assertEquals(2, items.size)
        assertEquals(0, items[0].anchorStart)
        assertEquals(4, items[0].anchorEnd)
        assertEquals(4, items[1].anchorStart)
        assertEquals(10, items[1].anchorEnd)
    }

    @Test
    fun `段距空隙锚点取上一个文本行结束位置`() {
        val items = buildScrollItems(
            listOf(
                line("段落", 0, 6),
                PageElement.Gap(10),
                line("后续", 6, 12),
            ),
        )
        assertEquals(6, items[1].anchorStart)
        assertEquals(6, items[1].anchorEnd)
        assertEquals(6, items[2].anchorStart)
    }

    @Test
    fun `图片锚点取排版游标且不推进`() {
        val items = buildScrollItems(
            listOf(
                line("正文", 0, 4),
                PageElement.Image("https://example.com/a.png", null, 100),
                line("图后", 4, 8),
            ),
        )
        assertEquals(4, items[1].anchorStart)
        assertEquals(4, items[1].anchorEnd)
        assertEquals(4, items[2].anchorStart)
        assertEquals(8, items[2].anchorEnd)
    }

    @Test
    fun `分隔线行锚点为游标自身且不占用区间`() {
        val items = buildScrollItems(
            listOf(
                line("段一", 0, 5),
                line("——————", 5, 5),
                line("段二", 5, 9),
            ),
        )
        assertEquals(5, items[1].anchorStart)
        assertEquals(5, items[1].anchorEnd)
        assertEquals(5, items[2].anchorStart)
    }

    @Test
    fun `二分定位在重复锚点与字符间隙下保持顺序查找结果`() {
        val random = Random(0)
        var cursor = 0
        val items = buildScrollItems(List(1_000) {
            if (random.nextBoolean()) {
                PageElement.Gap(1)
            } else {
                val start = cursor + random.nextInt(3)
                cursor = start + random.nextInt(4)
                line("正文", start, cursor)
            }
        })
        for (offset in -1..cursor + 1) {
            val expected = items.indexOfFirst { it.anchorEnd > offset }
                .takeIf { it >= 0 } ?: items.lastIndex
            assertEquals("offset=$offset", expected, items.scrollIndexForChar(offset))
        }
        assertEquals(0, items.scrollIndexForChar(Int.MIN_VALUE))
        assertEquals(items.lastIndex, items.scrollIndexForChar(Int.MAX_VALUE))
        assertEquals(0, emptyList<ScrollItem>().scrollIndexForChar(0))
    }

    @Test
    fun `十万行定位仅需对数次访问`() {
        var accesses = 0
        val element = PageElement.Gap(1)
        val items = object : AbstractList<ScrollItem>() {
            override val size = 100_000
            override fun get(index: Int): ScrollItem {
                accesses++
                return ScrollItem(index.toLong(), element, index, index + 1)
            }
        }

        assertEquals(99_999, items.scrollIndexForChar(99_999))
        assertTrue("accesses=$accesses", accesses <= 17)
    }

    @Test
    fun `开头的空隙锚点为0`() {
        val items = buildScrollItems(
            listOf(PageElement.Gap(10), line("正文", 0, 4)),
        )
        assertEquals(0, items[0].anchorStart)
        assertEquals(0, items[0].anchorEnd)
    }
}
