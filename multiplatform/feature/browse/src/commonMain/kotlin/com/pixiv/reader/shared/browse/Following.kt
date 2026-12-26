package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.feature.follow.data.Following
import com.pixiv.reader.feature.follow.ui.FollowScreen
import androidx.compose.runtime.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import kotlinx.coroutines.launch

@Composable
internal fun FollowingFeed(state: BrowseState, detail: @Composable () -> Unit) {
    val app = LocalApp.current
    val filters = LocalFeedFilter.current.withoutNovelLanguage()
    val following = remember(state, app.catalog) {
        state.following?.takeIf { it.first === app.catalog }?.second ?: Following(
            app.catalog, launch = { app.runTask(block = it) }, authorLimit = 12, filterAuthors = true,
        ).also { state.following = app.catalog to it }
    }
    LaunchedEffect(following, filters) { following.select(filters) }
    FollowScreen(
        state.pane, following, app.actions::compareUserNames,
        filterKey = filters, initial = state.query, onSection = state::choose,
        grid = { state.results(it).grid },
        cards = desktopCards(state.selection),
        detail = detail,
    )
}
