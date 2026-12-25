package com.pixiv.reader.app.navigation

import android.net.Uri
import android.util.Log
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.pixiv.reader.core.common.parse.BackStep
import com.pixiv.reader.core.common.parse.BookStep
import com.pixiv.reader.core.common.parse.OpenTarget
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.common.parse.backStep
import com.pixiv.reader.core.common.parse.bookStep
import androidx.navigation.toRoute
import com.pixiv.reader.core.common.model.TagType
import com.pixiv.reader.feature.user.ui.MeSettingsCategory
import com.pixiv.reader.feature.watchlist.WatchlistSegment

internal class AppNavigator(val nav: NavHostController) {
    fun back() = nav.safeBack()
    fun open(route: String) = nav.navigate(route)
    fun openIllust(id: Long) = nav.navigate(IllustDestination(id))
    fun openNovel(id: Long) = nav.navigate(NovelDestination(id))
    fun openUser(id: Long) = nav.navigate(UserDestination(id))
    fun openSeries(id: Long) = nav.navigate(NovelSeriesDestination(id))
    fun openMangaSeries(id: Long) = nav.navigate(MangaSeriesDestination(id))
    fun openViewer(id: Long, page: Int) = nav.navigate(ViewerDestination(id, page))
    fun openReader(id: Long) = nav.navigate(ReaderDestination(id))

    fun openNovelFromReader(id: Long) {
        val current = nav.currentBackStackEntry?.book() as? OpenTarget.Reader ?: return
        val target = PixivLink(PixivLinkType.NOVEL, id)
        if (bookStep(current, nav.previousBackStackEntry?.book(), target) == BookStep.RETURN) back() else openNovel(id)
    }

    fun openReaderFromNovel(id: Long) {
        val current = nav.currentBackStackEntry?.book() as? PixivLink ?: return
        val previous = nav.previousBackStackEntry?.book(onlineOnly = true)
        if (bookStep(current, previous, OpenTarget.Reader(id)) == BookStep.RETURN) back() else openReader(id)
    }

    fun openIllustComments(id: Long) = open("comments/illust/$id")
    fun openNovelComments(id: Long) = open("comments/novel/$id")
    fun openBookmarkUsers(id: Long) = nav.navigate(BookmarkUsersDestination(id))
    fun openWatchlist(segment: WatchlistSegment) = open("watchlist?type=${segment.routeValue}")
    fun openCover(url: String) = open("image_preview?url=${Uri.encode(url)}")
    fun openImage(url: String, title: String) = open("image_preview?url=${Uri.encode(url)}&title=${Uri.encode(title)}")
    fun openFanboxWeb(url: String, title: String) = open("fanbox_web?url=${Uri.encode(url)}&title=${Uri.encode(title)}")
    fun openComicWork(workId: Long) = open("comic_work/$workId")
    fun openReverseSearch(uri: String? = null) {
        val route = if (uri.isNullOrBlank()) "reverse_search" else "reverse_search?uri=${Uri.encode(uri)}"
        open(route)
    }
    fun openSettings(category: MeSettingsCategory) = open("settings/${category.routeValue}")
    fun searchIllustTag(tag: String) = nav.navigateTagSearch(tag, TagType.ILLUST)
    fun searchNovelTag(tag: String) = nav.navigateTagSearch(tag, TagType.NOVEL)

    // 章节切换用 popUpTo(inclusive=true) 替换栈，使返回键直接退出阅读器
    fun replaceReader(id: Long, toEnd: Boolean) {
        val current = nav.currentBackStackEntry?.book(onlineOnly = true)
        if (bookStep(current, null, OpenTarget.Reader(id)) != BookStep.REPLACE) return
        nav.navigate(ReaderDestination(id, toEnd)) { popUpTo<ReaderDestination> { inclusive = true } }
    }
}

private fun NavBackStackEntry.book(onlineOnly: Boolean = false): OpenTarget? = when {
    destination.hasRoute<ReaderDestination>() -> OpenTarget.Reader(toRoute<ReaderDestination>().novelId)
    !onlineOnly && destination.hasRoute<LocalReaderDestination>() -> OpenTarget.Reader(toRoute<LocalReaderDestination>().novelId)
    destination.hasRoute<NovelDestination>() -> PixivLink(PixivLinkType.NOVEL, toRoute<NovelDestination>().novelId)
    else -> null
}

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

/** 压栈新 main 搜索会话而非清栈：popUpTo(main) 会弹掉排行/详情来源页导致返回链断裂。 */
private fun NavHostController.navigateTagSearch(tag: String, tagType: TagType = TagType.ILLUST) {
    val sn = if (tagType == TagType.NOVEL) "&sn=1" else ""
    navigate("main?search=${Uri.encode(tag)}$sn") {
        launchSingleTop = true
    }
}
