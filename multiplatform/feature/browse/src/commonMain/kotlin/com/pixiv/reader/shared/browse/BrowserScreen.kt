package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.common.model.HomeSession
import com.pixiv.reader.core.common.config.MangaContentType
import com.pixiv.reader.core.common.model.ChannelFeeds
import com.pixiv.reader.core.ui.component.grid.HomeChannels
import com.pixiv.reader.core.ui.component.grid.MangaChannels
import com.pixiv.reader.feature.novel.ui.NovelChannels
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.ui.component.layout.ListDetailScaffold
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private fun Feed.listTitle(): StringResource = when (this) {
    Feed.HOME -> Res.string.home_recommend
    Feed.MANGA -> Res.string.manga_content_manga
    Feed.NOVELS, Feed.USER_NOVELS -> Res.string.novel_title
    Feed.FOLLOWING, Feed.NOVEL_FOLLOWING, Feed.ALL_FOLLOWING -> Res.string.home_follow
    Feed.USER_RANK -> Res.string.ranking_user_title
    Feed.FOLLOWING_USERS -> Res.string.user_following_title
    Feed.RELATED_USERS -> Res.string.user_tab_related
    Feed.USER_WORKS -> Res.string.user_stat_illust
    Feed.RELATED -> Res.string.detail_section_related
    Feed.USER_NOVEL_SERIES -> Res.string.novel_series_title
    Feed.USER_MANGA_SERIES -> Res.string.manga_series_title
    else -> error("Not a standalone feed")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    state: BrowseState,
    rootTab: MainTab? = null,
) {
    val app = LocalApp.current
    val q = state.query
    val page = q.page(rootTab)
    when (page) {
        BrowsePage.STORED -> return StoredWorksScreen(state)
        BrowsePage.FANBOX -> return FanboxScreen(q)
        BrowsePage.COMIC -> return ComicScreen(q)
        BrowsePage.ARTICLES -> return ArticleScreen(state)
        BrowsePage.BOOKMARK_USERS, BrowsePage.USER_BOOKMARKS, BrowsePage.USER_FOLLOWING -> return UserListing(state)
        BrowsePage.NOTIFICATIONS -> return NotificationScreen(state)
        BrowsePage.WATCHLIST -> return WatchlistScreen(state)
        BrowsePage.MANGA_SERIES -> return MangaSeriesScreen(state)
        BrowsePage.NOVEL_SERIES -> return NovelSeriesScreen(state)
        BrowsePage.BOOKMARKS -> return BookmarkPager(state)
        BrowsePage.SEARCH, BrowsePage.RANKING, BrowsePage.FEED -> Unit
    }
    val home = rootTab == MainTab.HOME
    val novel = rootTab == MainTab.NOVEL
    val manga = rootTab == MainTab.MANGA
    val follow = rootTab == MainTab.FOLLOW
    val discover = page == BrowsePage.SEARCH
    if (q.feed in rankingFeeds) return RankingPane(state)
    val back = detailPaneBackAction(state.selection, app.back)
    val results = state.results(q)
    val scope = rememberCoroutineScope()
    LaunchedEffect(state, discover, app.catalog) {
        if (discover) state.trends.load(scope, fetch = app.catalog::trending)
    }
    val detail: @Composable () -> Unit = {
        state.pane.Content { work -> WorkDetail(work, close = state.pane::close, onRelated = state.pane::replace) }
    }
    if (follow) return FollowingFeed(state, detail)
    if (home || manga || novel) {
        val prefs by app.library.preferences.collectAsState()
        val filter = remember(prefs, rootTab) { prefs.feedFilter(state.initial) }
        val error = stringResource(Res.string.load_more_failed_retry)
        @Composable
        fun ChannelCard(work: Work, dual: Boolean) {
            FeedCard(work, prefs, state.selection?.key == work.key, null,
                open = { item -> state.pane.openWork(item, dual, app) { entry, _ -> entry } })
        }
        when {
            home -> {
                val tab = if (q.feed == Feed.FOLLOWING) HomeFeed.FOLLOW else HomeFeed.RECOMMEND
                val session = remember(state, app) {
                    HomeSession(scope, app.catalog::trending, trends = state.trends, initial = tab) { key, rules ->
                        state.results(key.query).controllerFor(app, key.query, rules)
                    }
                }
                LaunchedEffect(session) { session.loadTags() }
                LaunchedEffect(session, filter) { session.channels.bind(filter) }
                HomeChannels(
                    state.selection, state.pane::close, session, tab, { state.choose(it.query) },
                    state.trending, { it.term }, { it.label }, { app.search() }, app::searchIllustTag, app,
                    error = error, id = Work::id, grid = { state.results(it.query).grid },
                    card = { work, _, dual -> ChannelCard(work, dual) }, detail = detail,
                )
            }
            manga -> {
                val channels = remember(state, app) {
                    ChannelFeeds(scope, MangaContentType.entries, q.artworkType) { tab, rules ->
                        val query = tab.query()
                        state.results(query).controllerFor(app, query, rules)
                    }
                }
                LaunchedEffect(channels, filter) { channels.bind(filter) }
                MangaChannels(
                    state.selection, state.pane::close, q.artworkType, channels, { state.choose(it.query()) }, app,
                    error = error, id = Work::id, grid = { results.grid },
                    card = { work, _, dual -> ChannelCard(work, dual) }, detail = detail,
                )
            }
            else -> {
                val initial = if (!state.novelTabApplied) NovelChannel.initial(prefs.novelDefaultTab)
                    else NovelChannel.entries.firstOrNull { it.query() == q } ?: NovelChannel.RECOMMEND
                val channels = remember(state, app) {
                    ChannelFeeds.novels(scope, initial) { tab, rules ->
                        val query = tab.query()
                        state.results(query).controllerFor(app, query, rules)
                    }
                }
                LaunchedEffect(channels, filter) { channels.bind(filter) }
                NovelChannels(
                    selected = state.selection, onClose = state.pane::close,
                    onOpenDocument = { app.runTask { app.actions.chooseDocument()?.let(app.navigate) } },
                    pages = app, initial = initial, channels = channels,
                    onSelect = {
                        state.novelTabApplied = true
                        state.choose(it.query())
                    },
                    id = Work::id, list = { state.results(it.query()).list },
                    watches = rememberWatches(state, embedded = true), watchError = error,
                    characters = app.actions::novelCount, onOpenSeries = { item, _ -> app.openSeries(item.id) },
                    recent = { ContinueReading() }, card = { work, dual -> ChannelCard(work, dual) }, detail = detail,
                )
            }
        }
        return
    }
    ListDetailScaffold(
        selected = state.selection,
        onClose = state.pane::close,
        minListWidth = 400.dp,
        topBar = {
            if (!discover) TopAppBar(
                navigationIcon = { if (rootTab == null) BackButton(back) },
                title = {
                    Text(
                        stringResource(q.feed.listTitle()), maxLines = 1, style = MaterialTheme.typography.titleLarge,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    Action(Icons.Filled.Refresh, Res.string.desktop_refresh) { results.refresh++ }
                },
            )
        },
        listContent = { pane ->
            val onOpen: (Work) -> Unit = { selection ->
                state.pane.openWork(selection, pane, app) { item, _ -> item }
            }
            Column(Modifier.fillMaxSize()) {
                if (discover) {
                    DiscoverPane(state, onOpen)
                    return@Column
                }
                key(q) {
                    val empty = if (q.feed == Feed.USER_RANK) Res.string.ranking_user_empty else Res.string.home_empty
                    FeedList(q, results, state.selection, onOpen, Modifier.weight(1f), empty)
                }
            }
        },
        detailPane = detail,
    )
}
