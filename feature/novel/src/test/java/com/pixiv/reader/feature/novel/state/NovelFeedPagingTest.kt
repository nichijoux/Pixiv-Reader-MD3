package com.pixiv.reader.feature.novel.state

import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NovelFeedPagingTest {
    @Test fun savedTabAndLanguageOnlyChangeTheIntendedPage() {
        assertEquals(NovelChannel.FOLLOW, NovelChannel.initial(1))
        assertEquals(NovelChannel.RECOMMEND, NovelChannel.initial(2))
        val rules = FeedFilter(mutedTags = setOf("sky"), blockedUsers = setOf(6), blockedWorks = setOf("novel:7"))
        val changed = rules.copy(language = NovelLanguageFilter.JAPANESE)
        assertEquals(changed, NovelChannel.RECOMMEND.filter(changed))
        assertEquals(rules, NovelChannel.FOLLOW.filter(changed))
        assertEquals(rules, NovelChannel.WATCHLIST.filter(changed))
    }

    @Test
    fun `首载与刷新走同一首页加载路径并替换旧分页`() = runTest {
        val state = PageController<Int>()
        var requests = 0
        val fetch: suspend () -> PageBatch<Int> = {
            requests++
            if (requests == 1) PageBatch(listOf(1), "next") else PageBatch(listOf(9), null)
        }
        val fetchNext: suspend (String) -> PageBatch<Int> = { PageBatch(listOf(2), null) }

        state.first(fetch = fetch, fetchNext = fetchNext)
        state.more()
        state.reset()
        state.first(fetch = fetch, fetchNext = fetchNext)

        assertEquals(2, requests)
        assertEquals(listOf(9), state.items.value)
    }
}
