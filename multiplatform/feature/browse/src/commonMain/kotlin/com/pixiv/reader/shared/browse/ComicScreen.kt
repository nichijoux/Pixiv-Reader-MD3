package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.mapContent
import com.pixiv.reader.core.common.model.ComicTile
import com.pixiv.reader.feature.comic.state.ComicChaptersPage
import com.pixiv.reader.feature.comic.state.ComicRankingMode
import com.pixiv.reader.feature.comic.state.ComicRankingPage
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
    when {
        query.id > 0 -> ComicWorkPage(site, query.id)
        query.target == "search" -> ComicSearchPage(site, open)
        else -> ComicHomePage(site, open)
    }
}

@Composable
private fun ComicHomePage(site: ComicSource, open: (Long) -> Unit) {
    val app = LocalApp.current
    val top = siteRequest(site) { site.front() }
    var mode by rememberSaveable { mutableStateOf(ComicRankingMode.WEEKLY.name) }
    var label by rememberSaveable { mutableStateOf<String?>(null) }
    val labels = siteRequest(site) { site.labels().also { check(it.isNotEmpty()) } }
    val options = (labels.result as? LoadState.Content)?.data.orEmpty()
    val selected = label?.takeIf { it in options } ?: options.firstOrNull()
    val ranking = siteRequest(site, mode, selected, enabled = selected != null) {
        site.rankings(requireNotNull(selected), mode == ComicRankingMode.WEEKLY.name)
    }
    ComicHomeLayout(
        onBack = app.back, onOpenWork = open,
        onOpenSearch = { app.navigate(Destination.Listing(Query(Feed.COMIC, target = "search"))) },
        top = top.result, topRefreshing = top.refreshing,
        ranking = ComicRankingPage(options, ComicRankingMode.valueOf(mode), selected,
            if (labels.result is LoadState.Error) LoadState.Error() else ranking.result),
        rankingRefreshing = ranking.refreshing,
        loadTop = { top.reload() },
        refreshRanking = ranking::reload,
        selectRankingMode = { mode = it.name },
        selectLabel = { label = it },
        retry = { if (selected == null) labels.reload() else ranking.reload() },
    )
}

@Composable
private fun ComicSearchPage(site: ComicSource, open: (Long) -> Unit) {
    val app = LocalApp.current
    var query by rememberSaveable { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    val list = siteList(site, query, revision, enabled = query.isNotEmpty(), id = ComicTile::id) { cursor ->
        val number = cursor?.toInt() ?: 1
        val items = site.find(query, number)
        Page(items, if (items.size >= 30) (number + 1).toString() else null)
    }
    val page = list.state
    ComicSearchLayout(
        app.back, open, query, page.items, page.isLoading, page.isLoadingMore, page.hasMore, page.error,
        search = { input ->
            val value = input.trim()
            if (value == query) revision++ else query = value
        },
        retry = list.retry, loadMore = list.more,
    )
}

@Composable
private fun ComicWorkPage(site: ComicSource, id: Long) {
    val app = LocalApp.current
    val notices = LocalNotificationHostState.current
    val book = siteRequest(site, id) { site.work(id) }
    val episodes = siteRequest(site, id) { site.chapters(id, true) }
    var ascending by rememberSaveable(id) { mutableStateOf(true) }
    val sorted = episodes.result.mapContent { if (ascending) it else it.asReversed() }
    ComicWorkLayout(
        onBack = app.back,
        onOpenReader = { chapter ->
            val first = (book.result as? LoadState.Content)?.data?.firstEpisode
            val item = (sorted as? LoadState.Content)?.data?.firstOrNull { it.episode?.id == chapter }?.episode
                ?: first?.takeIf { it.id == chapter }
            val path = item?.viewerPath
            // 只打开站点返回的可读章节，限制为官方阅读器路径。
            if (item?.isReadable == true && path != null && path.substringBefore('?') == "/viewer/stories/$chapter") {
                app.runTask { app.actions.openLink("https://comic.pixiv.net$path") }
            } else app.message(Res.string.desktop_open_locked)
        },
        work = book.result,
        episodes = ComicChaptersPage(ascending, sorted),
        retry = {
            if (book.result is LoadState.Error) book.reload()
            if (episodes.result is LoadState.Error) episodes.reload()
        },
        toggleOrder = { ascending = !ascending },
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
