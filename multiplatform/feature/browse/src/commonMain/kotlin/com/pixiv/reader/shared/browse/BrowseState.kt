package com.pixiv.reader.shared.browse

import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.ui.component.layout.PaneSelection
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.feature.discover.state.SearchInput
import com.pixiv.reader.feature.discover.state.SearchDelivery
import com.pixiv.reader.feature.follow.data.FollowTimeline
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.AppUi

class BrowseState(val initial: Query) {
    var query by mutableStateOf(initial)
    internal val pane = PaneSelection<Work> { left, right -> left.key == right.key }
    val selection get() = pane.selected
    var author by mutableStateOf<Creator?>(null)
    var rankingLanguage by mutableStateOf<NovelLanguageFilter?>(null)
    var privateUsers by mutableStateOf(false)
    val isDiscover get() = initial.feed in searchFeeds
    internal var novelTabApplied = false
    var trending by mutableStateOf(emptyList<Trend>())
    internal var tagsLoaded = false
    internal var tagsRefresh = 0
    internal var input by mutableStateOf(SearchInput().submit(initial.text))
    internal val historyDelivery = SearchDelivery()
    internal var searchResults: Results? = null
    private val source = LinkedHashMap<Query, Results>()

    suspend fun reselect() {
        pane.close()
        (searchResults ?: results(query)).grid.animateScrollToItem(0)
    }

    internal fun results(q: Query): Results = source.getOrPut(q) {
        if (source.size >= 12) source.remove(source.keys.first())
        Results()
    }

    fun choose(next: Query) {
        if (next == query) return
        pane.close()
        query = next
    }
}

internal class Results {
    val grid = LazyStaggeredGridState()
    var key: Triple<Query, Catalog, FeedFilter>? = null
    var controller: FeedController? = null
    var timeline: FollowTimeline<Work, Work, Work>? = null
    var hasVisible by mutableStateOf(false)
    var applied = 0
    var localRevision = -1L
    var refresh by mutableIntStateOf(0)
}

internal fun newController(app: AppUi, query: Query, prefs: Preferences) = FeedController(
    query, app.catalog, app.library, prefs.feedFilter(query),
)
