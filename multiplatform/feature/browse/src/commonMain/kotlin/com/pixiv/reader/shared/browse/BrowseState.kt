package com.pixiv.reader.shared.browse

import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.AppUi

class BrowseState(val initial: Query) {
    var query by mutableStateOf(initial)
    var selection by mutableStateOf<Work?>(null)
    var author by mutableStateOf<Creator?>(null)
    var rankingLanguage by mutableStateOf<NovelLanguageFilter?>(null)
    var privateUsers by mutableStateOf(false)
    val isDiscover get() = initial.feed in searchFeeds
    internal var novelTabApplied = false
    var trending by mutableStateOf(emptyList<Trend>())
    var text by mutableStateOf(initial.text)
    private val source = LinkedHashMap<Query, Results>()

    suspend fun reselect() {
        selection = null
        results(query).grid.animateScrollToItem(0)
    }

    internal fun results(q: Query): Results = source.getOrPut(q) {
        if (source.size >= 12) source.remove(source.keys.first())
        Results()
    }

    fun choose(next: Query) {
        if (next == query) return
        selection = null
        query = next
    }
}

internal class Results {
    val grid = LazyStaggeredGridState()
    var key: Triple<Query, Catalog, List<Any>>? = null
    var controller: FeedController? = null
    var hasVisible by mutableStateOf(false)
    var applied = 0
    var localRevision = -1L
    var refresh by mutableIntStateOf(0)
}

internal fun newController(app: AppUi, query: Query, prefs: Preferences) = FeedController(
    query, app.catalog, app.library, ContentFilterConfig(prefs.hideAdult, prefs.hideAi),
    prefs.mutedTags.mapTo(mutableSetOf()) { it.lowercase() }, prefs.blockedUsers.toSet(),
    NovelLanguageFilter.from(prefs.novelDefaultLanguage),
)
