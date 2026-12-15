package com.pixiv.reader.feature.reader

import com.pixiv.reader.feature.reader.state.ReaderPage
import com.pixiv.reader.feature.reader.state.buildSpreads
import com.pixiv.reader.feature.reader.state.estimateCharFromOfficialPage
import com.pixiv.reader.feature.reader.state.estimateOfficialPage
import com.pixiv.reader.feature.reader.state.pageIndexForChar
import com.pixiv.reader.feature.reader.state.spreadIndexForChar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderPageMappingTest {

    @Test
    fun `十万页按字符定位只需对数次读取`() {
        var reads = 0
        val large = object : AbstractList<ReaderPage>() {
            override val size = 100_000
            override fun get(index: Int): ReaderPage {
                reads++
                return ReaderPage(index * 10, index * 10 + 8, emptyList())
            }
        }
        assertEquals(88_888, large.pageIndexForChar(888_889))
        assertTrue(reads <= 19)
    }

    @Test
    fun `纯图片章节没有字符位置时从第一屏打开`() {
        val images = List(5) { ReaderPage(0, 0, emptyList()) }
        assertEquals(0, images.pageIndexForChar(0))
        assertEquals(0, buildSpreads(images, 2).spreadIndexForChar(0))
    }

    @Test
    fun `空页共享锚点时命中正文而间隙保留前页`() {
        val mixed = listOf(
            ReaderPage(0, 8, emptyList()),
            ReaderPage(8, 8, emptyList()),
            ReaderPage(8, 20, emptyList()),
            ReaderPage(22, 30, emptyList()),
        )
        assertEquals(2, mixed.pageIndexForChar(8))
        assertEquals(2, mixed.pageIndexForChar(21))
        assertEquals(1, buildSpreads(mixed, 2).spreadIndexForChar(8))
    }

    private val pages = listOf(
        ReaderPage(startChar = 0, endChar = 100, elements = emptyList()),
        ReaderPage(startChar = 100, endChar = 250, elements = emptyList()),
        ReaderPage(startChar = 250, endChar = 400, elements = emptyList()),
    )

    @Test
    fun `字符偏移定位到所在页`() {
        assertEquals(0, pages.pageIndexForChar(0))
        assertEquals(0, pages.pageIndexForChar(99))
        assertEquals(1, pages.pageIndexForChar(100))
        assertEquals(1, pages.pageIndexForChar(200))
        assertEquals(2, pages.pageIndexForChar(399))
    }

    @Test
    fun `越界偏移就近落页`() {
        assertEquals(0, pages.pageIndexForChar(-10))
        assertEquals(2, pages.pageIndexForChar(100000))
    }

    @Test
    fun `官方页码按比例换算且夹取范围`() {
        assertEquals(1, estimateOfficialPage(0, 400, 10))
        assertEquals(10, estimateOfficialPage(400, 400, 10))
        assertEquals(4, estimateOfficialPage(159, 400, 10))
        assertEquals(5, estimateOfficialPage(160, 400, 10))
        assertEquals(10, estimateOfficialPage(399, 400, 10))
        assertEquals(1, estimateOfficialPage(0, 0, 0))
    }

    @Test
    fun `官方页首往返换算不回退`() {
        for (length in listOf(1000, 1001, Int.MAX_VALUE)) {
            for (count in listOf(1, 5, 31, 999)) {
                for (page in 1..count) {
                    val offset = estimateCharFromOfficialPage(page, length, count)
                    assertEquals(page, estimateOfficialPage(offset, length, count))
                    if (page > 1) assertEquals(page - 1, estimateOfficialPage(offset - 1, length, count))
                }
            }
        }
    }

    @Test
    fun `官方页码反推字符偏移`() {
        assertEquals(0, estimateCharFromOfficialPage(1, 400, 10))
        assertEquals(120, estimateCharFromOfficialPage(4, 400, 10))
        assertEquals(0, estimateCharFromOfficialPage(0, 400, 10))
    }

    @Test
    fun `双页模式两两配对且末页落单右半留白`() {
        val spreads = buildSpreads(pages, columns = 2)
        assertEquals(2, spreads.size)
        assertEquals(0, spreads[0].startChar)
        assertEquals(250, spreads[0].endChar)
        assertEquals(pages[0], spreads[0].left)
        assertEquals(pages[1], spreads[0].right)
        assertEquals(pages[2], spreads[1].left)
        assertNull(spreads[1].right)
        assertEquals(250, spreads[1].startChar)
        assertEquals(400, spreads[1].endChar)
        assertEquals(2, spreads[0].columns)
    }

    @Test
    fun `单页模式逐页包装为整宽跨页`() {
        val spreads = buildSpreads(pages, columns = 1)
        assertEquals(3, spreads.size)
        assertEquals(pages[0], spreads[0].left)
        assertNull(spreads[0].right)
        assertEquals(1, spreads[0].columns)
        assertEquals(0, spreads[0].startChar)
        assertEquals(100, spreads[0].endChar)
    }

    @Test
    fun `空页列表配对为空跨页列表`() {
        assertEquals(0, buildSpreads(emptyList(), columns = 1).size)
        assertEquals(0, buildSpreads(emptyList(), columns = 2).size)
    }

    @Test
    fun `字符偏移定位到所在跨页`() {
        val spreads = buildSpreads(pages, columns = 2)
        assertEquals(0, spreads.spreadIndexForChar(0))
        assertEquals(0, spreads.spreadIndexForChar(99))
        assertEquals(0, spreads.spreadIndexForChar(150))
        assertEquals(1, spreads.spreadIndexForChar(250))
        assertEquals(1, spreads.spreadIndexForChar(399))
    }

    @Test
    fun `越界偏移就近落跨页`() {
        val spreads = buildSpreads(pages, columns = 2)
        assertEquals(0, spreads.spreadIndexForChar(-10))
        assertEquals(1, spreads.spreadIndexForChar(100000))
    }
}
