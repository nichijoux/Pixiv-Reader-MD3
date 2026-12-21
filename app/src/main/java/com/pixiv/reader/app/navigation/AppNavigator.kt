package com.pixiv.reader.app.navigation

import android.net.Uri
import android.util.Log
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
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

    // 详情和阅读器可互相打开，同一作品优先退回上一页，避免反复压栈。
    fun openNovelFromReader(id: Long) {
        val current = nav.currentDestination ?: return
        if (!current.hasRoute<ReaderDestination>() && !current.hasRoute<LocalReaderDestination>()) return
        val previous = nav.previousBackStackEntry
        if (previous?.destination?.hasRoute<NovelDestination>() == true &&
            previous.toRoute<NovelDestination>().novelId == id
        ) back() else openNovel(id)
    }

    fun openReaderFromNovel(id: Long) {
        if (nav.currentDestination?.hasRoute<NovelDestination>() != true) return
        val previous = nav.previousBackStackEntry
        if (previous?.destination?.hasRoute<ReaderDestination>() == true &&
            previous.toRoute<ReaderDestination>().novelId == id
        ) back() else openReader(id)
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
        nav.navigate(ReaderDestination(id, toEnd)) { popUpTo<ReaderDestination> { inclusive = true } }
    }
}

/**
 * 栈底静默忽略，防 pop 过渡中穿透连点再次触发 navigateUp 弹出 startDestination 导致空栈竞态；
 * 外部深链单页栈则显式回到 main。
 */
private fun NavHostController.safeBack() {
    if (previousBackStackEntry != null) {
        navigateUp()
    } else if (
        currentDestination?.run {
            route == ROUTE_REVERSE_SEARCH || route == ROUTE_DOWNLOADS || hasRoute<IllustDestination>() || hasRoute<NovelDestination>() ||
                hasRoute<ReaderDestination>() || hasRoute<UserDestination>() ||
                hasRoute<NovelSeriesDestination>() || hasRoute<MangaSeriesDestination>()
        } == true
    ) {
        navigate(ROUTE_MAIN) {
            popUpTo(graph.id) { inclusive = true }
            launchSingleTop = true
        }
    } else {
        Log.d("PixivNavGraph", "safeBack: 栈底忽略（穿透/误触/越界返回），避免空栈")
    }
}

/** 压栈新 main 搜索会话而非清栈：popUpTo(main) 会弹掉排行/详情来源页导致返回链断裂。 */
private fun NavHostController.navigateTagSearch(tag: String, tagType: TagType = TagType.ILLUST) {
    val sn = if (tagType == TagType.NOVEL) "&sn=1" else ""
    navigate("main?search=${Uri.encode(tag)}$sn") {
        launchSingleTop = true
    }
}
