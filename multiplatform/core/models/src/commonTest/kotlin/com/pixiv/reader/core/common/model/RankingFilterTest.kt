package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Page
import com.pixiv.reader.shared.Work
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RankingFilterTest {
    @Test fun multiPageOnlyPreservesRanksAndGlobalFiltersAcrossPages() = runTest {
        val single = Work(1, Kind.ILLUST, "single", Creator(7, "artist"))
        val multi = single.copy(id = 2, pageCount = 3)
        val rules = ContentFilterConfig(hideR18 = true, hideAi = true)
        val board = RankingBoard.ILLUST
        val session = RankingSession(
            board, board.modes, launch = { task -> launch(start = CoroutineStart.UNDISPATCHED) { task() } },
            fetch = { _, cursor ->
                if (cursor == null) Page(listOf(single, multi.copy(id = 3, adult = true)), "more")
                else Page(listOf(single, multi.copy(id = 4, ai = true), multi))
            },
            keyOf = Work::key,
        )
        val content: (Work) -> Boolean = { rules.acceptsWork(it.adult, it.ai) }
        val language = NovelLanguageFilter.ALL
        session.browseFilter = board.displayFilter(language, true, content)
        session.select("day")
        assertTrue(session.loaded().isEmpty())
        val page = session.pageFor("day").state
        assertEquals("more", page.value.cursor)
        session.more("day")
        assertEquals(listOf(multi), session.loaded(board.request()))
        assertEquals(listOf(1, 2, 4, 5), page.value.ranks)
        session.browseFilter = board.displayFilter(language, false, content)
        assertEquals(listOf(single, multi), session.loaded())
        assertEquals(true, RankingBoard.MANGA.displayFilter(language, true, content)?.invoke(single))
    }
}
