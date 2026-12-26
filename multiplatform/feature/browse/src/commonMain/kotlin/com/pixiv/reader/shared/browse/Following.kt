package com.pixiv.reader.shared.browse

import com.pixiv.reader.feature.follow.data.FollowAuthors
import com.pixiv.reader.feature.follow.ui.FollowScreen
import com.pixiv.reader.core.common.model.PageBatch
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.sortedUsers
import com.pixiv.reader.feature.follow.data.FollowSession
import com.pixiv.reader.feature.follow.data.followRows
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import kotlinx.coroutines.launch

@Composable
internal fun FollowingFeed(state: BrowseState, detail: @Composable () -> Unit) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val filters = remember(prefs) { prefs.feedFilter(Query(Feed.ALL_FOLLOWING)) }
    val session = remember(state, app.catalog) {
        state.following?.takeIf { it.first === app.catalog }?.second ?: FollowSession(
            launch = { app.runTask(block = it) },
            create = { author, rules -> app.catalog.following(author ?: 0L, rules) },
            authorLimit = 12,
        ).also { state.following = app.catalog to it }
    }
    val authors = remember(state, app.catalog) {
        state.authors?.takeIf { it.first === app.catalog }?.second ?: FollowAuthors<Work>(
            launch = { app.runTask(block = it) }, id = Work::id,
            fetch = { hidden, cursor ->
                val page = app.catalog.fetch(Query(Feed.FOLLOWING_USERS, privateOnly = hidden), cursor)
                PageBatch(page.items, page.cursor)
            },
            visible = { rules, item -> rules.accepts(Query(Feed.FOLLOWING_USERS), item) },
        ).also { state.authors = app.catalog to it }
    }
    LaunchedEffect(session, filters) {
        session.select(session.selectedUserId.value, filters)
        authors.select(filters)
    }
    FollowScreen(
        state.pane, session, authors,
        creators = { items ->
            remember(items, prefs.followSortMode, app.actions) {
                FollowSortMode.from(prefs.followSortMode).sortedUsers(
                    items, name = { it.creator.name }, latest = { it.date }, compareNames = app.actions::compareUserNames,
                ).map(Work::creator)
            }
        },
        filterKey = filters, initial = state.query, onSection = state::choose,
        rows = { items, type, owner -> items.followRows(type, owner, Work::isNovel) { it.creator.id } },
        itemKey = Work::key, grid = { state.results(it).grid },
        item = { work, _, dual ->
            FeedCard(work, prefs, state.selection?.key == work.key, null,
                { state.pane.openWork(it, dual, app) { row, _ -> row } }, following = true)
        },
        detail = detail,
    )
}
