package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.feature.reader.data.NovelTextSearch
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderSearchSessionTest {
    @Test
    fun `连续改词只选中最后一次的首个命中且清空立即取消`() = runTest {
        val doc = NovelDocument(emptyList(), "ab中文AB")
        val search = ReaderSearchSession(this, StandardTestDispatcher(testScheduler)) { doc }
        search.search("中")
        advanceTimeBy(100)
        search.search("ab")
        advanceTimeBy(100)
        assertTrue(search.state.value.pending)
        assertTrue(search.state.value.matches.isEmpty())
        advanceUntilIdle()
        assertEquals(ReaderSearchState("ab", false, listOf(0, 4), 0), search.state.value)
        search.move(1)
        search.move(1)
        assertEquals(1, search.state.value.index)
        search.search("文")
        assertEquals(-1, search.state.value.index)
        search.search("")
        assertEquals(ReaderSearchState(), search.state.value)
        advanceUntilIdle()
        assertEquals(ReaderSearchState(), search.state.value)
    }

    @Test
    fun searchClearsSelectionOnMissingWordAndRespectsBothEnds() = runTest {
        val doc = NovelDocument(emptyList(), "甲乙甲")
        val search = ReaderSearchSession(this, StandardTestDispatcher(testScheduler)) { doc }
        search.search("甲")
        advanceUntilIdle()
        search.move(-1)
        assertEquals(0, search.state.value.index)
        search.move(1)
        search.move(1)
        assertEquals(1, search.state.value.index)
        search.search("丙")
        advanceUntilIdle()
        assertEquals(ReaderSearchState("丙"), search.state.value)
    }

    @Test
    fun `同内容的另一章节也不会收到旧搜索结果`() = runTest {
        var doc = NovelDocument(emptyList(), "相同正文")
        val search = ReaderSearchSession(this, StandardTestDispatcher(testScheduler)) { doc }
        search.search("文")
        advanceTimeBy(80)
        doc = doc.copy()
        advanceUntilIdle()
        assertEquals(ReaderSearchState(), search.state.value)
    }

    @Test
    fun `命中可跨分段并保留原文下标和非重叠语义`() {
        val text = "字".repeat(4095) + "跨段AbC跨段aBc"
        assertEquals(listOf(4095, 4100), NovelTextSearch.search(text, "跨段abc"))
        assertEquals(listOf(0, 2), NovelTextSearch.search("aaaaa", "aa"))
        assertEquals(listOf(0, 3), NovelTextSearch.search("😊\n😊", "😊"))
        assertTrue(NovelTextSearch.search(text, " \n").isEmpty())
        assertEquals((0 until 500).toList(), NovelTextSearch.search(text, "字"))
    }

    @Test
    fun `长文无匹配也能中断扫描`() {
        var checks = 0
        assertThrows(CancellationException::class.java) {
            NovelTextSearch.search("正文".repeat(100_000), "不存在") {
                if (++checks == 2) throw CancellationException()
            }
        }
        assertEquals(2, checks)
    }

    @Test
    fun `大小写混排与原有不区分大小写全文搜索一致`() {
        val random = Random(42)
        val alphabet = listOf("文", "汉", "İ", "ı", "i", "ß", "ẞ", "a", "A", "K", "K", "😊", "𐐀", "𐐨", "[", "{", " ")
        val text = alphabet.joinToString("") + buildString { repeat(700) { append(alphabet.random(random)) } }
        val queries = alphabet + List(120) {
            val start = random.nextInt(text.length - 6)
            text.substring(start, start + random.nextInt(1, 7))
        }
        for (query in queries.filterNot { it.isBlank() }) {
            val expected = mutableListOf<Int>()
            var offset = 0
            while (true) {
                val match = text.indexOf(query, offset, ignoreCase = true)
                if (match < 0) break
                expected.add(match)
                offset = match + query.length
            }
            assertEquals(query, expected, NovelTextSearch.search(text, query))
        }
    }
}
