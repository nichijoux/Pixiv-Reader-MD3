package com.pixiv.reader.shared.browse

import com.pixiv.reader.feature.follow.data.Following
import com.pixiv.reader.feature.follow.ui.FollowScreen
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import kotlinx.coroutines.launch

@Composable
internal fun FollowingFeed(state: BrowseState, detail: @Composable () -> Unit) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val filters = remember(prefs) { prefs.feedFilter(Query(Feed.ALL_FOLLOWING)) }
    val following = remember(state, app.catalog) {
        state.following?.takeIf { it.first === app.catalog }?.second ?: Following(
            app.catalog, { it }, launch = { app.runTask(block = it) }, authorLimit = 12, filterAuthors = true,
        ).also { state.following = app.catalog to it }
    }
    LaunchedEffect(following, filters) { following.select(filters) }
    FollowScreen(
        state.pane, following, FollowSortMode.from(prefs.followSortMode), app.actions::compareUserNames,
        filterKey = filters, initial = state.query, onSection = state::choose,
        grid = { state.results(it).grid },
        item = { work, _, dual ->
            FeedCard(work, prefs, state.selection?.key == work.key, null,
                { state.pane.openWork(it, dual, app) { row, _ -> row } }, following = true)
        },
        detail = detail,
    )
}
