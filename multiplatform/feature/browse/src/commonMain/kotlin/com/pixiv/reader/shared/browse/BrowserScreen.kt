package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.common.model.ChannelFeeds
import com.pixiv.reader.core.ui.component.list.channelPage
import com.pixiv.reader.core.ui.component.grid.HomeChannels
import com.pixiv.reader.core.ui.component.grid.MangaChannels
import com.pixiv.reader.feature.novel.ui.NovelChannels
import com.pixiv.reader.core.ui.component.list.FeedPage
import com.pixiv.reader.core.ui.component.card.seriesCard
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

internal fun Feed.label(): StringResource = when (this) {
    Feed.HOME -> Res.string.home_recommend
    Feed.MANGA -> Res.string.manga_content_manga
    Feed.NOVELS -> Res.string.novel_title
    Feed.FOLLOWING, Feed.NOVEL_FOLLOWING, Feed.ALL_FOLLOWING -> Res.string.home_follow
    Feed.ILLUST_RANK -> Res.string.illust_ranking_title
    Feed.USER_RANK -> Res.string.ranking_user_title
    Feed.AI_RANK -> Res.string.ranking_ai_title
    Feed.ERA_RANK -> Res.string.ranking_era_title
    Feed.WALLPAPER_RANK -> Res.string.ranking_wallpaper_title
    Feed.MANGA_RANK -> Res.string.manga_ranking_title
    Feed.NOVEL_RANK -> Res.string.novel_ranking_title
    Feed.FOLLOWING_USERS -> Res.string.user_following_title
    Feed.HISTORY -> Res.string.history_title
    Feed.LATER -> Res.string.read_later_title
    Feed.NOTIFICATIONS -> Res.string.notification_title
    Feed.BOOKMARKS, Feed.BOOKMARK_NOVELS -> Res.string.me_bookmarks_title
    Feed.SEARCH, Feed.SEARCH_USERS, Feed.SEARCH_NOVELS -> Res.string.cmd_nav_search
    Feed.BOOKMARK_USERS -> Res.string.illust_bookmark_users_title
    Feed.RELATED_USERS -> Res.string.user_tab_related
    Feed.USER_WORKS -> Res.string.user_stat_illust
    Feed.USER_NOVELS -> Res.string.novel_title
    Feed.RELATED -> Res.string.detail_section_related
    Feed.SERIES, Feed.USER_NOVEL_SERIES -> Res.string.novel_series_title
    Feed.MANGA_SERIES, Feed.USER_MANGA_SERIES -> Res.string.manga_series_title
    Feed.WATCH_NOVELS, Feed.WATCH_MANGA -> Res.string.watchlist_title
    Feed.COMIC -> Res.string.comic_title
    Feed.ARTICLES -> Res.string.desktop_pixivision
    Feed.FANBOX -> Res.string.desktop_fanbox
}

internal val searchFeeds = setOf(Feed.SEARCH, Feed.SEARCH_NOVELS, Feed.SEARCH_USERS)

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
    LaunchedEffect(state, home, discover, app.catalog) {
        if (home || discover) state.trends.load(scope, fetch = app.catalog::trending)
    }
    val detail: @Composable () -> Unit = {
        state.pane.Content { work -> WorkDetail(work, close = state.pane::close, onRelated = state.pane::replace) }
    }
    if (follow) return FollowingFeed(state, detail)
    if (home || manga || novel) {
        val prefs by app.library.preferences.collectAsState()
        val queries = when {
            home -> homeFeeds
            manga -> mangaFeeds
            else -> novelFeeds
        }
        val filter = remember(prefs, queries) { prefs.feedFilter(queries.first()) }
        val channels = remember(state, app, queries, filter) {
            ChannelFeeds<Query, Work>(
                scope, queries, initial = null,
                rules = { query, rules -> if (query.feed == Feed.NOVELS) rules else rules.withoutNovelLanguage() },
            ) { query, rules -> state.results(query).controllerFor(app, query, rules) }.also { it.bind(filter) }
        }
        val error = stringResource(Res.string.load_more_failed_retry)
        val initial = if (!state.novelTabApplied) NovelChannel.initial(prefs.novelDefaultTab)
            else NovelChannel.entries[novelFeeds.indexOf(q).coerceAtLeast(0)]
        val active = if (novel && !state.novelTabApplied) novelFeeds[initial.ordinal] else q
        LaunchedEffect(channels, active) { channels.select(active) }
        @Composable
        fun ChannelCard(work: Work, dual: Boolean) {
            FeedCard(work, prefs, state.selection?.key == work.key, null,
                open = { item -> state.pane.openWork(item, dual, app) { entry, _ -> entry } })
        }
        when {
            home -> HomeChannels<Work, Trend>(
                state.selection, state.pane::close, homeFeeds.indexOf(q).coerceAtLeast(0),
                { state.choose(homeFeeds[it]) }, state.trending, { it.term }, { it.label },
                search = { app.search() },
                searchTag = app::searchIllustTag,
                pages = app,
                feed = { index, current -> channels.channelPage(homeFeeds[index], current, error) },
                refresh = { index ->
                    channels.load(homeFeeds[index], refresh = true)
                    if (index == 0) state.trends.load(scope, refresh = true, fetch = app.catalog::trending)
                },
                id = Work::id,
                grid = { state.results(homeFeeds[it]).grid },
                card = { work, _, dual -> ChannelCard(work, dual) }, detail = detail,
            )
            manga -> MangaChannels<Work>(
                state.selection, state.pane::close, q.artworkType,
                onSelect = { tab -> state.choose(mangaFeeds.first { it.artworkType == tab }) },
                pages = app, feed = { channels.channelPage(q, errorLabel = error) },
                refresh = { channels.load(q, refresh = true) }, id = Work::id, grid = { results.grid },
                card = { work, _, dual -> ChannelCard(work, dual) }, detail = detail,
            )
            else -> NovelChannels<Work, Work>(
                selected = state.selection, onClose = state.pane::close,
                onOpenDocument = { app.runTask { app.actions.chooseDocument()?.let(app.navigate) } },
                pages = app,
                initial = initial,
                onSelect = {
                    state.novelTabApplied = true
                    state.choose(novelFeeds[it.ordinal])
                },
                onRefresh = {
                    if (it == NovelChannel.WATCHLIST) app.resetWatchUndo(true)
                    channels.load(novelFeeds[it.ordinal], refresh = true)
                },
                novels = { tab, current -> channels.channelPage(novelFeeds[tab.ordinal], current, error) },
                id = Work::id, list = { state.results(novelFeeds[it.ordinal]).list },
                watched = { current ->
                    val query = novelFeeds[NovelChannel.WATCHLIST.ordinal]
                    val page = channels.channelPage(query, current, error)
                    val enriched = enrichedSeries(page.state.items, true)
                    FeedPage(page.state.copy(items = enriched), { app.resetWatchUndo(true); page.retry() }, page.more, page.refreshing)
                },
                watchId = Work::id, watchStates = { app.watchStates(true).collectAsState().value },
                series = { it.seriesCard() }, characters = app.actions::novelCount,
                onOpenSeries = { item, _ -> app.openSeries(item.id) },
                onOpenAuthor = { app.openUser(it.creator.id) },
                recent = { ContinueReading() }, card = { work, dual -> ChannelCard(work, dual) }, detail = detail,
            )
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
                        stringResource(q.feed.label()), maxLines = 1, style = MaterialTheme.typography.titleLarge,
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
                if (selection.kind == Kind.ARTICLE) {
                    val url = selection.link
                    if (url == null) app.message(Res.string.desktop_open_locked)
                    else app.runTask { app.actions.openLink(url) }
                } else state.pane.openWork(selection, pane, app) { item, _ -> item }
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

private val homeFeeds = listOf(Query(Feed.HOME), Query(Feed.FOLLOWING))
private val mangaFeeds = listOf(Query(Feed.MANGA), Query(Feed.HOME), Query(Feed.HOME, contentType = "ugoira"))
private val novelFeeds = NovelChannel.entries.map {
    when (it) {
        NovelChannel.RECOMMEND -> Query(Feed.NOVELS)
        NovelChannel.FOLLOW -> Query(Feed.NOVEL_FOLLOWING, target = "public")
        NovelChannel.WATCHLIST -> Query(Feed.WATCH_NOVELS)
    }
}
