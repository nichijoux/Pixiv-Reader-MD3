package com.pixiv.reader.shared.browse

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
import com.pixiv.reader.feature.manga.MangaContentType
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
private val bookmarks = setOf(Feed.BOOKMARKS, Feed.BOOKMARK_NOVELS)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    state: BrowseState,
    rootTab: String? = null,
) {
    val app = LocalApp.current
    if (state.query.feed == Feed.HISTORY || state.query.feed == Feed.LATER) {
        StoredWorksScreen(state)
        return
    }
    if (state.query.feed == Feed.FANBOX) {
        FanboxScreen(state.query)
        return
    }
    if (state.query.feed == Feed.COMIC) {
        ComicScreen(state.query)
        return
    }
    if (state.query.feed == Feed.ARTICLES) {
        ArticleScreen(state)
        return
    }
    if (state.query.feed == Feed.BOOKMARK_USERS ||
        state.query.id > 0 && state.query.feed in setOf(Feed.BOOKMARKS, Feed.FOLLOWING_USERS)) {
        UserListing(state)
        return
    }
    if (state.query.feed == Feed.NOTIFICATIONS) {
        NotificationScreen(state)
        return
    }
    if (rootTab != "novel_tab" && (state.query.feed == Feed.WATCH_NOVELS || state.query.feed == Feed.WATCH_MANGA)) {
        WatchlistScreen(state)
        return
    }
    if (state.query.feed == Feed.MANGA_SERIES) {
        MangaSeriesScreen(state)
        return
    }
    if (state.query.feed == Feed.SERIES) {
        NovelSeriesScreen(state)
        return
    }
    if (state.query.feed in bookmarks) {
        BookmarkPager(state)
        return
    }
    val home = rootTab == "home_tab"
    val novel = rootTab == "novel_tab"
    val manga = rootTab == "manga_tab"
    val follow = rootTab == "follow_tab"
    val back = detailPaneBackAction(state.selection, app.back)
    val q = state.query
    val results = state.results(q)
    fun openList(feed: Feed) = app.navigate(Destination.Listing(Query(feed)))
    val tagRefresh = if (home) state.results(Query(Feed.HOME)).refresh else 0
    val scope = rememberCoroutineScope()
    LaunchedEffect(state, home, q.feed in searchFeeds, tagRefresh, app.catalog) {
        if (home || q.feed in searchFeeds) {
            state.trends.load(scope, refresh = tagRefresh != state.tagsRefresh, fetch = app.catalog::trending)
            state.tagsRefresh = tagRefresh
        }
    }
    val detail: @Composable () -> Unit = {
        state.pane.Content { work -> WorkDetail(work, close = state.pane::close, onRelated = state.pane::replace) }
    }
    if (home || manga || novel) {
        val prefs by app.library.preferences.collectAsState()
        val menu = remember(state) { WorkMenu() }
        WorkMenuHost(menu)
        @Composable
        fun ChannelCard(work: Work, dual: Boolean) {
            FeedCard(work, menu, prefs, state.selection?.key == work.key, null,
                open = { item -> state.pane.open(item, dual) { app.navigate(Destination.Detail(it)) } })
        }
        when {
            home -> HomeChannels<Work, Trend>(
                state.selection, state.pane::close, homeFeeds.indexOf(q).coerceAtLeast(0),
                { state.choose(homeFeeds[it]) }, state.trending, { it.term }, { it.label },
                search = { openList(Feed.SEARCH) },
                searchTag = { app.navigate(Destination.Listing(Query(Feed.SEARCH, it))) },
                notifications = { openList(Feed.NOTIFICATIONS) },
                feed = { index, current -> homeFeeds[index].let { catalogPage(it, state.results(it), current) } },
                refresh = { state.results(homeFeeds[it]).refresh++ }, id = Work::id,
                grid = { state.results(homeFeeds[it]).grid },
                card = { work, _, dual -> ChannelCard(work, dual) }, detail = detail,
            )
            manga -> MangaChannels<Work>(
                state.selection, state.pane::close, q.artworkType,
                onSelect = { tab ->
                    state.choose(when (tab) {
                        MangaContentType.MANGA -> Query(Feed.MANGA)
                        MangaContentType.ILLUST -> Query(Feed.HOME)
                        MangaContentType.UGOIRA -> Query(Feed.HOME, contentType = "ugoira")
                    })
                },
                watchlist = { openList(Feed.WATCH_MANGA) }, mangaRanking = { openList(Feed.MANGA_RANK) },
                illustRanking = { openList(Feed.ILLUST_RANK) }, feed = { catalogPage(q, results) },
                refresh = { results.refresh++ }, id = Work::id, grid = { results.grid },
                card = { work, _, dual -> ChannelCard(work, dual) }, detail = detail,
            )
            else -> NovelChannels<Work, Work>(
                selected = state.selection, onClose = state.pane::close,
                onOpenDocument = { app.runTask { app.actions.chooseDocument()?.let(app.navigate) } },
                onOpenRanking = { openList(Feed.NOVEL_RANK) },
                initial = if (!state.novelTabApplied) NovelChannel.initial(prefs.novelDefaultTab)
                    else NovelChannel.entries[novelFeeds.indexOf(q).coerceAtLeast(0)],
                onSelect = {
                    state.novelTabApplied = true
                    state.choose(novelFeeds[it.ordinal])
                },
                onRefresh = {
                    if (it == NovelChannel.WATCHLIST) app.resetWatchUndo(true)
                    state.results(novelFeeds[it.ordinal]).refresh++
                },
                novels = { tab, current -> novelFeeds[tab.ordinal].let { catalogPage(it, state.results(it), current) } },
                id = Work::id, list = { state.results(novelFeeds[it.ordinal]).list },
                watched = { current ->
                    val query = novelFeeds[NovelChannel.WATCHLIST.ordinal]
                    val page = catalogPage(query, state.results(query), current)
                    val enriched = enrichedSeries(page.state.items, true)
                    FeedPage(page.state.copy(items = enriched), { app.resetWatchUndo(true); page.retry() }, page.more, page.refreshing)
                },
                watchId = Work::id, watchStates = { app.watchStates(true).collectAsState().value },
                series = { it.seriesCard() }, characters = app.actions::novelCount,
                onOpenSeries = { item, _ -> app.navigate(Destination.Listing(Query(Feed.SERIES, id = item.id))) },
                onOpenAuthor = { app.openDetail(it.creator.id, Kind.USER) },
                recent = { ContinueReading() }, card = { work, dual -> ChannelCard(work, dual) }, detail = detail,
            )
        }
        return
    }
    ListDetailScaffold(
        selected = state.selection,
        onClose = state.pane::close,
        minListWidth = if (follow) 240.dp else 400.dp,
        leading = { if (follow) FollowUsers(state) },
        topBar = {
            if (q.feed in rankingFeeds) {
                RankingTitle(state, back)
            } else if (!follow && q.feed !in searchFeeds) TopAppBar(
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
                when (selection.kind) {
                    Kind.USER -> app.navigate(Destination.Detail(selection))
                    Kind.ARTICLE -> if (selection.link != null) app.runTask {
                        app.actions.openLink(requireNotNull(selection.link))
                    } else app.message(Res.string.desktop_open_locked)
                    Kind.COMIC -> app.navigate(Destination.Listing(Query(Feed.COMIC, id = selection.id)))
                    Kind.SERIES -> app.navigate(Destination.Listing(Query(
                        if (selection.novelSeries) Feed.SERIES else Feed.MANGA_SERIES, id = selection.id)))
                    else -> state.pane.open(selection, pane) { app.navigate(Destination.Detail(it)) }
                }
            }
            Column(Modifier.fillMaxSize()) {
                when {
                    follow -> {
                        FollowingFeed(state, onOpen)
                        return@Column
                    }
                    q.feed in searchFeeds -> {
                        DiscoverPane(state, onOpen)
                        return@Column
                    }
                    q.feed in rankingFeeds -> {
                        RankingPane(state, onOpen)
                        return@Column
                    }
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
private val novelFeeds = NovelChannel.entries.map {
    when (it) {
        NovelChannel.RECOMMEND -> Query(Feed.NOVELS)
        NovelChannel.FOLLOW -> Query(Feed.NOVEL_FOLLOWING, target = "public")
        NovelChannel.WATCHLIST -> Query(Feed.WATCH_NOVELS)
    }
}
