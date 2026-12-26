package com.pixiv.reader.app.navigation

import android.net.Uri
import android.util.Log
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.pixiv.reader.core.common.parse.BackStep
import com.pixiv.reader.core.common.parse.OpenTarget
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.core.common.parse.backStep
import androidx.navigation.toRoute
import com.pixiv.reader.feature.watchlist.WatchlistSegment
import com.pixiv.reader.shared.*

internal class AppNavigator(val nav: NavHostController) : PageActions({ nav.showPage(it) }) {
    fun back() = nav.safeBack()
    fun open(route: String) = nav.navigate(route)
    fun openViewer(id: Long, page: Int) = nav.navigate(ViewerDestination(id, page))
    fun command(target: Destination) = nav.showPage(target, fromCommand = true)

    fun openNovelFromReader(id: Long) {
        val current = nav.currentBackStackEntry?.book() as? OpenTarget.Reader ?: return
        follow(current, detailPage(id, Kind.NOVEL))
    }

    fun openReaderFromNovel(id: Long) {
        val current = nav.currentBackStackEntry?.book() as? PixivLink ?: return
        follow(current, Destination.Reader(id))
    }

    fun replaceReader(id: Long, toEnd: Boolean) {
        val current = nav.currentBackStackEntry?.book(onlineOnly = true) as? OpenTarget.Reader ?: return
        follow(current, Destination.Reader(id, toEnd = toEnd))
    }

    private fun follow(current: OpenTarget, target: Destination) {
        target.followBook(current, nav.previousBackStackEntry?.book(onlineOnly = true), ::back) { replace ->
            if (replace && target is Destination.Reader) {
                nav.navigate(ReaderDestination(target.id, target.toEnd)) { popUpTo<ReaderDestination> { inclusive = true } }
            } else navigate(target)
        }
    }

    fun openIllustComments(id: Long) = open("comments/illust/$id")
    fun openNovelComments(id: Long) = open("comments/novel/$id")
    fun openCover(url: String) = open("image_preview?url=${Uri.encode(url)}")
    fun openImage(url: String, title: String) = open("image_preview?url=${Uri.encode(url)}&title=${Uri.encode(title)}")
    fun openFanboxWeb(url: String, title: String) = open("fanbox_web?url=${Uri.encode(url)}&title=${Uri.encode(title)}")
}

private fun NavHostController.showPage(target: Destination, fromCommand: Boolean = false) {
    fun route(path: String) = navigate(path) { launchSingleTop = fromCommand || path == ROUTE_DOWNLOADS }
    when (target) {
        is Destination.Detail -> with(target.work) {
            when {
                isImage -> navigate(IllustDestination(id))
                isNovel -> navigate(NovelDestination(id))
                kind == Kind.USER -> navigate(UserDestination(id))
                else -> error("无法打开详情 $kind")
            }
        }
        is Destination.Viewer -> navigate(ViewerDestination(target.work.id, target.page))
        is Destination.Reader -> navigate(ReaderDestination(target.id, target.toEnd))
        is Destination.Settings -> route(if (target.section == "blocked") ROUTE_BLOCKED else "settings/${target.section}")
        Destination.Disclaimer -> route(ROUTE_DISCLAIMER)
        Destination.AddAccount -> route(ROUTE_ADD_ACCOUNT)
        Destination.Downloads -> if (currentDestination?.route != ROUTE_DOWNLOADS) route(ROUTE_DOWNLOADS)
        Destination.ReverseSearch -> route("reverse_search")
        is Destination.Listing -> with(target.query) {
            when (page()) {
                BrowsePage.SEARCH -> {
                    // 搜索保留原来的来源页，sn 仍兼容旧发现页和小说标签链接。
                    if (text.isEmpty()) navigate("main?sn=discover")
                    else {
                        val sn = if (feed == Feed.SEARCH_NOVELS) "&sn=1" else ""
                        navigate("main?search=${Uri.encode(text)}$sn") { launchSingleTop = !fromCommand }
                    }
                }
                BrowsePage.USER_BOOKMARKS -> navigate(UserBookmarksDestination(id))
                BrowsePage.USER_FOLLOWING -> navigate(UserFollowingDestination(id))
                BrowsePage.BOOKMARK_USERS -> navigate(BookmarkUsersDestination(id))
                BrowsePage.NOVEL_SERIES -> navigate(NovelSeriesDestination(id))
                BrowsePage.MANGA_SERIES -> navigate(MangaSeriesDestination(id))
                BrowsePage.BOOKMARKS -> route(ROUTE_BOOKMARKS)
                BrowsePage.WATCHLIST -> {
                    val segment = if (feed == Feed.WATCH_MANGA) WatchlistSegment.MANGA else WatchlistSegment.NOVEL
                    route("$ROUTE_WATCHLIST?type=${segment.routeValue}")
                }
                BrowsePage.STORED -> route(if (feed == Feed.HISTORY) ROUTE_HISTORY else ROUTE_READ_LATER)
                BrowsePage.NOTIFICATIONS -> route(
                    if (id == 0L) ROUTE_NOTIFICATION else "notification_group/$id?title=${Uri.encode(text)}"
                )
                BrowsePage.ARTICLES -> route(ROUTE_PIXIVISION)
                BrowsePage.COMIC -> route(when {
                    id > 0 -> "comic_work/$id"
                    this.target == "search" -> ROUTE_COMIC_SEARCH
                    else -> ROUTE_COMIC_HOME
                })
                BrowsePage.FANBOX -> route(if (text.isEmpty()) ROUTE_FANBOX_HOME else "fanbox_post/$text")
                BrowsePage.RANKING -> route(rankingRoutes.getValue(feed))
                BrowsePage.FEED -> error("频道不作为独立页面打开 $feed")
            }
        }
    }
}

private fun NavBackStackEntry.book(onlineOnly: Boolean = false): OpenTarget? =
    if (!onlineOnly && destination.hasRoute<LocalReaderDestination>()) {
        OpenTarget.Reader(toRoute<LocalReaderDestination>().novelId)
    } else currentPage().onlineBook()

private fun NavHostController.safeBack() {
    val singlePage = currentDestination?.run {
        route == ROUTE_REVERSE_SEARCH || route == ROUTE_DOWNLOADS || hasRoute<IllustDestination>() ||
            hasRoute<NovelDestination>() || hasRoute<ReaderDestination>() || hasRoute<UserDestination>() ||
            hasRoute<NovelSeriesDestination>() || hasRoute<MangaSeriesDestination>()
    } == true
    when (backStep(previousBackStackEntry != null, home = singlePage)) {
        BackStep.POP -> navigateUp()
        BackStep.HOME -> navigate(ROUTE_MAIN) {
            popUpTo(graph.id) { inclusive = true }
            launchSingleTop = true
        }
        else -> Log.d("PixivNavGraph", "safeBack: 栈底忽略")
    }
}
