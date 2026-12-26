package com.pixiv.reader.shared.browse

import com.pixiv.reader.feature.bookmark.BookmarkCollection
import com.pixiv.reader.feature.notification.InboxController
import com.pixiv.reader.feature.discover.state.SearchType
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.model.TrendingTags
import com.pixiv.reader.core.ui.component.layout.PaneSelection
import com.pixiv.reader.core.common.model.RankingSession
import com.pixiv.reader.feature.discover.state.SearchSession
import com.pixiv.reader.feature.discover.state.SearchDelivery
import com.pixiv.reader.feature.follow.data.FollowSession
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.AppUi

class BrowseState(val initial: Query) {
    var query by mutableStateOf(initial)
    internal val pane = PaneSelection<Work> { left, right -> left.key == right.key }
    val selection get() = pane.selected
    internal var following: Pair<Catalog, FollowSession<Work, Work, Work>>? = null
    var author by mutableStateOf<Creator?>(null)
    internal var rankings: RankingSession<Work, Results>? = null
    internal var rankingSource: Pair<Catalog, FeedFilter>? = null
    var privateUsers by mutableStateOf(false)
    val isDiscover get() = initial.page() == BrowsePage.SEARCH
    internal var novelTabApplied = false
    internal val trends = TrendingTags<Trend>()
    internal val trending @Composable get() = trends.tags.collectAsState().value
    internal var tagsRefresh = 0
    internal var bookmarks: BookmarkCollection<Work>? = null
    internal var bookmarkSource: Triple<Catalog, Pair<Long, Long>, FeedFilter>? = null
    internal var search: SearchSession? = null
    internal var searchSource: Pair<Catalog, FeedFilter>? = null
    internal val historyDelivery = SearchDelivery()
    internal var searchResults: Results? = null
    private val source = LinkedHashMap<Query, Results>()

    suspend fun reselect() {
        pane.close()
        val target = searchResults ?: results(query)
        val column = query.feed == Feed.BOOKMARK_NOVELS || query.feed == Feed.NOVELS || query.feed == Feed.NOVEL_FOLLOWING ||
            initial.feed == Feed.NOVELS && query.feed == Feed.WATCH_NOVELS ||
            isDiscover && search?.type?.value != SearchType.ILLUST
        if (column) target.list.animateScrollToItem(0)
        else target.grid.animateScrollToItem(0)
    }

    internal fun results(q: Query): Results {
        if (q.feed in rankingFeeds) rankings?.let { session ->
            if (q.date == session.selectedDate.value.orEmpty()) return session.stateFor(q.rankingQuery().mode)
        }
        return source.getOrPut(q) {
            if (source.size >= 12) source.remove(source.keys.first())?.controller?.invalidate()
            Results()
        }
    }

    fun choose(next: Query) {
        if (next == query) return
        pane.close()
        query = next
    }
}

internal class Results {
    val grid = LazyStaggeredGridState()
    val list by lazy(LazyThreadSafetyMode.NONE) { LazyListState() }
    var key: Triple<Query, Catalog, FeedFilter>? = null
    var controller: FeedController? = null
    var inbox: Pair<Triple<Catalog, Long, Long>, InboxController>? = null
    var hasVisible by mutableStateOf(false)
    var applied = 0
    var localRevision = -1L
    var refresh by mutableIntStateOf(0)
}

internal fun newController(app: AppUi, query: Query, prefs: Preferences) = FeedController(
    query, app.catalog, app.library, prefs.feedFilter(query),
)
