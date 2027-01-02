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
    fun hanPairsKeepOverlappingCandidatesAcrossScanBoundaries() {
        val text = "文".repeat(4_094) + "甲甲乙甲乙"
        assertEquals(listOf(4095, 4097), NovelTextSearch.search(text, "甲乙"))
        val mixed = "文".repeat(4_094) + "甲甲甲Ab𐐀甲甲aB𐐨"
        assertEquals(listOf(4095, 4101), NovelTextSearch.search(mixed, "甲甲ab𐐨"))
        assertTrue(NovelTextSearch.search(mixed, "甲甲ab𐐩").isEmpty())
        assertEquals((0 until 1000 step 2).toList(), NovelTextSearch.search(text, "文文"))
        var checks = 0
        assertThrows(CancellationException::class.java) {
            NovelTextSearch.search(text, "甲丙") { if (++checks == 2) throw CancellationException() }
        }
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
    fun longPatternsKeepOffsetsCaseFoldingAndNonOverlappingMatches() {
        val query = "ab".repeat(512) + "cbab"
        val start = "aB".repeat(50_000)
        val text = start + query.uppercase() + query
        assertEquals(listOf(start.length, start.length + query.length), NovelTextSearch.search(text, query))
        assertEquals(listOf(0, 64), NovelTextSearch.search("文".repeat(150), "文".repeat(64)))
        assertTrue(NovelTextSearch.search(start, query).isEmpty())
        assertThrows(CancellationException::class.java) {
            var checks = 0
            NovelTextSearch.search(start, query) { if (++checks == 3) throw CancellationException() }
        }
    }

    @Test
    fun unmatchedSurrogatesCannotShiftTheMatchOrCompleteAnotherCharacter() {
        for (word in listOf("𐐀b", "𐐀".repeat(24) + "b", "甲乙𐐀b")) {
            val text = "\uD801" + word.lowercase() + word
            assertEquals(listOf(1, 1 + word.length), NovelTextSearch.search(text, word))
        }
        assertTrue(NovelTextSearch.search("a😎甲", "\uD83D😎").isEmpty())
        assertTrue(NovelTextSearch.search("甲乙\uD801𐐀b", "甲乙𐐀b").isEmpty())
        assertEquals(listOf(1), NovelTextSearch.search("a\uD83Db", "\uD83D"))
    }

    @Test
    fun longPatternsWithSupplementaryLettersCheckEachWholeCodePoint() {
        val prefix = "𐐀😊".repeat(24)
        val query = prefix + "𐐀😎"
        val before = prefix.repeat(137)
        val input = before + query.lowercase() + query + prefix
        assertEquals(listOf(before.length, before.length + query.length), NovelTextSearch.search(input, query))
        assertEquals(listOf(0), NovelTextSearch.search(query, query))
        assertTrue(NovelTextSearch.search(before, query).isEmpty())
    }

    @Test
    fun `大小写混排与原有不区分大小写全文搜索一致`() {
        val random = Random(42)
        val alphabet = listOf("文", "汉", "İ", "ı", "i", "ß", "ẞ", "a", "A", "K", "K", "😊", "𐐀", "𐐨", "[", "{", " ")
        val text = alphabet.joinToString("") + buildString { repeat(700) { append(alphabet.random(random)) } }
        val queries = alphabet + List(120) {
            val start = random.nextInt(text.length - 6)
            text.substring(start, start + random.nextInt(1, 7))
        } + List(120) {
            val start = random.nextInt(text.length - 120)
            text.substring(start, start + random.nextInt(32, 121))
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
