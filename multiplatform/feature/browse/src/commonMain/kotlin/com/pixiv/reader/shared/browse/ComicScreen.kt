package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.network.comic.ComicSource
import com.pixiv.reader.feature.comic.state.ComicHome
import com.pixiv.reader.feature.comic.state.ComicRankingMode
import com.pixiv.reader.feature.comic.state.ComicWorkController
import com.pixiv.reader.feature.comic.state.comicSearchTerm
import com.pixiv.reader.feature.comic.state.officialPage
import com.pixiv.reader.feature.comic.ui.ComicHomeLayout
import com.pixiv.reader.feature.comic.ui.ComicSearchLayout
import com.pixiv.reader.feature.comic.ui.ComicWorkLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*

@Composable
internal fun ComicScreen(query: Query) {
    val app = LocalApp.current
    val session by app.accounts.state.collectAsState()
    val site = remember(app.catalog, session.connectionVersion) { app.catalog.comics }
    val open: (Long) -> Unit = { app.navigate(Destination.Listing(Query(Feed.COMIC, id = it))) }
    key(site, query) {
        when {
            query.id > 0 -> ComicWorkPage(site, query.id)
            query.target == "search" -> ComicSearchPage(site, open)
            else -> ComicHomePage(site, open)
        }
    }
}

@Composable
private fun ComicHomePage(site: ComicSource, open: (Long) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var mode by rememberSaveable { mutableStateOf(ComicRankingMode.WEEKLY.name) }
    var label by rememberSaveable { mutableStateOf<String?>(null) }
    val home = remember {
        ComicHome(scope, site, ComicRankingMode.valueOf(mode), label) { app.message(Res.string.core_msg_refresh_failed) }
    }
    LaunchedEffect(home) { home.start() }
    val top by home.top.result.collectAsState()
    val topRefreshing by home.top.refreshing.collectAsState()
    val ranking by home.ranking.collectAsState()
    val rankingRefreshing by home.rankingRefreshing.collectAsState()
    ComicHomeLayout(
        onBack = app.back, onOpenWork = open,
        onOpenSearch = { app.navigate(Destination.Listing(Query(Feed.COMIC, target = "search"))) },
        top = top, topRefreshing = topRefreshing,
        ranking = ranking, rankingRefreshing = rankingRefreshing,
        loadTop = home::loadTop, refreshRanking = home::refreshRanking,
        selectRankingMode = { mode = it.name; home.selectRankingMode(it) },
        selectLabel = { label = it; home.selectLabel(it) },
        retry = home::retry,
    )
}

@Composable
private fun ComicSearchPage(site: ComicSource, open: (Long) -> Unit) {
    val app = LocalApp.current
    var query by rememberSaveable { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    val list = comicResults(site, query, revision)
    val page = list.state
    ComicSearchLayout(
        app.back, open, query, page.items, page.isLoading, page.isLoadingMore, page.hasMore, page.error,
        search = { input ->
            comicSearchTerm(input, query, page.isLoading || page.isLoadingMore)?.let { term ->
                if (term == query) revision++ else query = term
            }
        },
        retry = list.retry, loadMore = list.more,
    )
}

@Composable
private fun ComicWorkPage(site: ComicSource, id: Long) {
    val app = LocalApp.current
    val notices = LocalNotificationHostState.current
    val scope = rememberCoroutineScope()
    var ascending by rememberSaveable(id) { mutableStateOf(true) }
    val controller = remember { ComicWorkController(scope, site, id, ascending) }
    LaunchedEffect(controller) { controller.start() }
    val book by controller.work.result.collectAsState()
    val episodes by controller.chapters.collectAsState()
    LaunchedEffect(episodes.ascending) { ascending = episodes.ascending }
    ComicWorkLayout(
        onBack = app.back,
        onOpenReader = { chapter ->
            val first = (book as? LoadState.Content)?.data?.firstEpisode
            val page = episodes.readableChapter(chapter, first)?.officialPage()
            if (page == null) app.message(Res.string.desktop_open_locked)
            else app.runTask { app.actions.openLink(page) }
        },
        work = book, episodes = episodes,
        retry = controller::retry,
        toggleOrder = controller::toggleOrder,
        formatLikes = app.actions::count,
        parseColor = ::comicColor,
        onLocked = { notices?.show(it, NotificationType.Info) },
    )
}

internal fun comicColor(raw: String): Color? {
    if (!raw.startsWith('#') || raw.length !in listOf(7, 9)) return null
    val value = raw.substring(1).toUIntOrNull(16) ?: return null
    return Color(if (raw.length == 7) value.toInt() or 0xff000000.toInt() else value.toInt())
}
