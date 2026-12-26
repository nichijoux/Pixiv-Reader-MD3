package com.pixiv.reader.shared.browse

import com.pixiv.reader.feature.follow.data.Following
import com.pixiv.reader.core.common.model.ArticlePreview
import com.pixiv.reader.core.common.model.FeedChannel
import com.pixiv.reader.feature.bookmark.BookmarkCollection
import com.pixiv.reader.feature.notification.InboxController
import com.pixiv.reader.feature.discover.state.SearchType
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.model.TrendingTags
import com.pixiv.reader.core.ui.component.layout.WorkPane
import com.pixiv.reader.core.common.model.RankingSession
import com.pixiv.reader.core.common.model.UserPages
import com.pixiv.reader.feature.discover.state.SearchSession
import com.pixiv.reader.feature.discover.state.SearchDelivery
import com.pixiv.reader.shared.*

internal fun workPane() = WorkPane<Work>(same = { left, right -> left.key == right.key }) { work, _ -> work }

class BrowseState(val initial: Query) {
    var query by mutableStateOf(initial)
    internal val pane = workPane()
    val selection get() = pane.selected
    internal var following: Pair<Catalog, Following<Work>>? = null
    internal var rankings: RankingSession<Work>? = null
    internal var userPages: UserPages<Work>? = null
    internal var rankingSource: Pair<Catalog, FeedFilter>? = null
    val isDiscover get() = initial.page() == BrowsePage.SEARCH
    internal var novelTabApplied = false
    internal val trends = TrendingTags<Trend>()
    internal val trending @Composable get() = trends.tags.collectAsState().value
    internal var bookmarks: BookmarkCollection<Work>? = null
    internal var bookmarkSource: Triple<Catalog, Pair<Long, Long>, FeedFilter>? = null
    internal var search: SearchSession<Work>? = null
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

    internal fun loaded() = when {
        query.feed in rankingFeeds -> rankings?.loaded(query.rankingQuery())
        query.feed == Feed.USER_WORKS -> userPages?.loadedWorks()
        isDiscover -> search?.let { it.items(it.type.value) }
        else -> source[query]?.controller?.pages?.items?.value
    }

    internal fun results(q: Query): Results {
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
    var articles: Pair<Catalog, FeedChannel<ArticlePreview>>? = null
    var inbox: Pair<Triple<Catalog, Long, Long>, InboxController>? = null
    var applied = 0
    var localRevision = -1L
    var refresh by mutableIntStateOf(0)
}
