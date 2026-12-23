package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.bookmark.BookmarkTopBar
import com.pixiv.reader.feature.home.HomeFeedChips
import com.pixiv.reader.feature.home.HomeSearchBar
import com.pixiv.reader.feature.home.HomeTopBar
import com.pixiv.reader.feature.manga.MangaContentType
import com.pixiv.reader.feature.manga.MangaTopBar
import com.pixiv.reader.feature.novel.ui.NovelTabs
import com.pixiv.reader.feature.novel.ui.NovelTopBar
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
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
    if (state.query.feed == Feed.WATCH_NOVELS || state.query.feed == Feed.WATCH_MANGA) {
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
    val home = rootTab == "home_tab"
    val novel = rootTab == "novel_tab"
    val manga = rootTab == "manga_tab"
    val follow = rootTab == "follow_tab"
    val back = detailPaneBackAction(state.selection, app.back)
    val q = state.query
    val session by app.accounts.state.collectAsState()
    val canSelect = session.active != null && q.feed in bookmarks && (q.id == 0L || q.id == session.active?.uid)
    var selecting by remember(q) { mutableStateOf(false) }
    val leaveSelection = { selecting = false }
    BackHandler(selecting, leaveSelection)
    val results = state.results(q)
    fun openList(feed: Feed) = app.navigate(Destination.Listing(Query(feed)))
    LaunchedEffect(home, q.feed in searchFeeds) {
        if ((home || q.feed in searchFeeds) && state.trending.isEmpty()) {
            try {
                state.trending = app.catalog.trending()
            } catch (e: CancellationException) { throw e } catch (_: Exception) {
                // 热门标签不可用时不阻断首页。
            }
        }
    }
    Scaffold(topBar = {
        if (home) HomeTopBar(
            activePage = homeFeeds.indexOf(q.feed).coerceAtLeast(0),
            onOpenNotifications = { openList(Feed.NOTIFICATIONS) },
        ) {
            HomeSearchBar({ openList(Feed.SEARCH) }, Modifier.fillMaxWidth())
        } else if (manga) MangaTopBar(
            tab = when {
                q.feed == Feed.MANGA -> MangaContentType.MANGA
                q.contentType == "ugoira" -> MangaContentType.UGOIRA
                else -> MangaContentType.ILLUST
            },
            onSelect = { tab ->
                state.choose(when (tab) {
                    MangaContentType.MANGA -> Query(Feed.MANGA)
                    MangaContentType.ILLUST -> Query(Feed.HOME)
                    MangaContentType.UGOIRA -> Query(Feed.HOME, contentType = "ugoira")
                })
            },
            onOpenWatchlist = { openList(Feed.WATCH_MANGA) },
            onOpenMangaRanking = { openList(Feed.MANGA_RANK) },
            onOpenIllustRanking = { openList(Feed.ILLUST_RANK) },
        ) else if (novel) NovelTopBar(
            onOpenDocument = { app.runTask { app.actions.chooseDocument()?.let(app.navigate) } },
            onOpenNovelRanking = { openList(Feed.NOVEL_RANK) },
        ) else if (q.feed in rankingFeeds) {
            RankingTitle(state, back)
        } else if (q.feed in bookmarks) {
            BookmarkTopBar(
                onBack = if (selecting) leaveSelection else back,
                hasVisible = canSelect && results.hasVisible,
                selectionMode = selecting,
                onToggle = {
                    state.selection = null
                    selecting = !selecting
                },
            )
        } else if (!follow && q.feed !in searchFeeds) TopAppBar(
            navigationIcon = { if (rootTab == null) BackButton(if (selecting) leaveSelection else back) },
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
    }) { padding ->
        Row(Modifier.padding(padding).fillMaxSize()) {
            if (follow) FollowUsers(state)
            ListDetailOverlay(
                selected = state.selection,
                onClose = { state.selection = null },
                modifier = Modifier.weight(1f),
                minListWidth = if (follow) 240.dp else 400.dp,
                listContent = { width, pane ->
                    val onOpen: (Work) -> Unit = { selection ->
                        when (selection.kind) {
                            Kind.USER -> app.navigate(Destination.Detail(selection))
                            Kind.ARTICLE -> if (selection.link != null) app.runTask {
                                app.actions.openLink(requireNotNull(selection.link))
                            } else app.message(Res.string.desktop_open_locked)
                            Kind.COMIC -> app.navigate(Destination.Listing(Query(Feed.COMIC, id = selection.id)))
                            Kind.SERIES -> app.navigate(Destination.Listing(Query(
                                if (selection.novelSeries) Feed.SERIES else Feed.MANGA_SERIES, id = selection.id)))
                            else -> if (pane) state.selection = selection else app.navigate(Destination.Detail(selection))
                        }
                    }
                    AdaptiveContentBox(maxWidth = width) {
                        Column(Modifier.fillMaxSize()) {
                            if (home || novel) {
                                RootPager(state, novel, onOpen)
                                return@Column
                            }
                            when {
                                follow -> {
                                    FollowingFeed(state, onOpen)
                                    return@Column
                                }
                                q.feed in searchFeeds -> {
                                    DiscoverPane(state, onOpen)
                                    return@Column
                                }
                                q.feed in bookmarks -> {
                                    BookmarkPager(state, onOpen, leaveSelection.takeIf { selecting }, canSelect)
                                    return@Column
                                }
                                q.feed in rankingFeeds -> {
                                    RankingPane(state, onOpen)
                                    return@Column
                                }
                            }
                            key(q) {
                                val banner = when {
                                    !manga || q.contentType == "ugoira" -> null
                                    q.feed == Feed.MANGA -> Feed.MANGA_RANK
                                    else -> Feed.ILLUST_RANK
                                }
                                val empty = when {
                                    q.feed == Feed.USER_RANK -> Res.string.ranking_user_empty
                                    !manga -> Res.string.home_empty
                                    q.feed == Feed.MANGA -> Res.string.manga_empty
                                    q.contentType == "ugoira" -> Res.string.manga_ugoira_empty
                                    else -> Res.string.manga_illust_empty
                                }
                                FeedList(q, results, state.selection, onOpen, Modifier.weight(1f), banner, empty)
                            }
                        }
                    }
                },
                detailPane = {
                    state.selection?.let { work ->
                        key(work.key) {
                            WorkDetail(work, close = { state.selection = null }, onRelated = { state.selection = it })
                        }
                    }
                },
            )
        }
    }
}

private val homeFeeds = listOf(Feed.HOME, Feed.FOLLOWING)
private val novelFeeds = listOf(Feed.NOVELS, Feed.NOVEL_FOLLOWING, Feed.WATCH_NOVELS)

@Composable
private fun ColumnScope.RootPager(state: BrowseState, novel: Boolean, onOpen: (Work) -> Unit) {
    val app = LocalApp.current
    val pages = if (novel) novelFeeds else homeFeeds
    val initial = if (novel && !state.novelTabApplied) app.library.preferences.value.novelDefaultTab
        else pages.indexOf(state.query.feed).coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = initial.coerceIn(pages.indices)) { pages.size }
    SideEffect { if (novel) state.novelTabApplied = true }
    val scope = rememberCoroutineScope()
    val select: (Int) -> Unit = { index -> scope.launch { pager.animateScrollToPage(index) } }
    LaunchedEffect(pager.currentPage) {
        state.choose(Query(pages[pager.currentPage]))
    }
    if (novel) {
        NovelTabs(pager.currentPage, select)
        ContinueReading()
    } else {
        HomeFeedChips(
            activePage = pager.currentPage,
            onSelect = select,
            trendingTags = state.trending,
            tagKey = { it.term },
            tagLabel = { it.label },
            onSearchTag = { app.navigate(Destination.Listing(Query(Feed.SEARCH, it))) },
        )
    }
    HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f)) { page ->
        val query = Query(pages[page])
        if (query.feed == Feed.WATCH_NOVELS) {
            WatchlistContent(state, query, true)
            return@HorizontalPager
        }
        val empty = when (query.feed) {
            Feed.NOVELS -> Res.string.novel_feed_empty
            Feed.NOVEL_FOLLOWING -> Res.string.novel_follow_empty
            else -> Res.string.home_empty
        }
        FeedList(query, state.results(query), state.selection, onOpen, Modifier.fillMaxSize(),
            banner = if (query.feed == Feed.NOVELS) Feed.NOVEL_RANK else null, empty = empty)
    }
}
