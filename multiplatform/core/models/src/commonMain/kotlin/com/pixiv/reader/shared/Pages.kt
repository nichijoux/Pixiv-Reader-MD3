package com.pixiv.reader.shared

import com.pixiv.reader.core.network.novel.SeriesChapterPage
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.media.LocalImagePages
import com.pixiv.reader.core.common.model.TagType
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchRequest
import com.pixiv.reader.feature.discover.state.SearchType

data class Page<T>(
    val items: List<T>,
    val cursor: String? = null,
    val watched: Boolean? = null,
    val series: Work? = null,
    // 仅畸形榜页需在投影与分页之间保留空位，不写入旧版首屏快照。
    @kotlin.jvm.Transient val rankSlots: List<T?>? = null,
    // 系列响应的首册可能不在本页。仅用于筛选封面，不参与目录计数和分册选择。
    @kotlin.jvm.Transient val firstInSeries: T? = null,
) {
    fun chapterPage() = SeriesChapterPage(items, cursor, series?.pageCount ?: 0, watched)

    fun seriesWorks(project: (T) -> Work) = Page(
        items.map(project), cursor?.takeIf(String::isNotBlank), watched, series,
    )
}

fun <T> Page<T>.window(header: T? = null) = PageBatch(rankSlots ?: items, cursor, header)

fun <T : Any, R : Any> rankedWorks(
    rows: List<T?>?,
    cursor: String?,
    entry: (Work, T) -> R,
    project: (T) -> Work,
): Page<R> {
    // 在丢弃无效行前确定各项的服务端位置。重复 ID 留给翻页窗口跨页去重。
    val slots = rows.orEmpty().map { row ->
        if (row == null) null else project(row).takeIf { it.id > 0 }?.let { entry(it, row) }
    }
    val items = slots.filterNotNull()
    return Page(items, cursor?.takeIf(String::isNotBlank), rankSlots = slots.takeIf { it.size != items.size })
}

enum class Feed {
    HOME, FOLLOWING, MANGA, NOVELS, NOVEL_FOLLOWING, FOLLOWING_USERS, ALL_FOLLOWING,
    ILLUST_RANK, MANGA_RANK, NOVEL_RANK, USER_RANK, AI_RANK, ERA_RANK, WALLPAPER_RANK,
    SEARCH, SEARCH_NOVELS, SEARCH_USERS,
    BOOKMARKS, BOOKMARK_NOVELS, USER_WORKS, USER_NOVELS, RELATED_USERS, BOOKMARK_USERS, RELATED, SERIES, MANGA_SERIES,
    USER_NOVEL_SERIES, USER_MANGA_SERIES, WATCH_NOVELS, WATCH_MANGA, HISTORY, LATER, NOTIFICATIONS, ARTICLES, COMIC, FANBOX
}

val SearchType.feed: Feed get() = when (this) {
    SearchType.ILLUST -> Feed.SEARCH
    SearchType.NOVEL -> Feed.SEARCH_NOVELS
    SearchType.USER -> Feed.SEARCH_USERS
}

fun Feed.searchTypeOrNull(): SearchType? = SearchType.entries.firstOrNull { it.feed == this }

val rankingBoards = mapOf(
    Feed.ILLUST_RANK to RankingBoard.ILLUST,
    Feed.MANGA_RANK to RankingBoard.MANGA,
    Feed.NOVEL_RANK to RankingBoard.NOVEL,
    Feed.AI_RANK to RankingBoard.AI,
    Feed.ERA_RANK to RankingBoard.ERA,
    Feed.WALLPAPER_RANK to RankingBoard.WALLPAPER,
    Feed.USER_RANK to RankingBoard.USERS,
)

val rankingFeeds = rankingBoards.keys - Feed.USER_RANK
fun Query.rankingQuery() = rankingBoards.getValue(feed).request(sort, date)

data class Query(
    val feed: Feed,
    val text: String = "",
    val id: Long = 0,
    val sort: String = "",
    val target: String = "",
    val startDate: String = "",
    val minBookmarks: Int = 0,
    val contentType: String = "",
    val filters: SearchFilters? = null,
    val request: SearchRequest? = null,
    val privateOnly: Boolean = false,
    val date: String = "",
)

enum class MainTab(val route: String, val initial: Feed?) {
    HOME("home_tab", Feed.HOME),
    MANGA("manga_tab", Feed.HOME),
    NOVEL("novel_tab", Feed.NOVELS),
    FOLLOW("follow_tab", Feed.ALL_FOLLOWING),
    ME("me_tab", null);

    companion object {
        const val DISCOVER = "discover_tab"
        fun from(route: String) = entries.first { it.route == route }
    }
}

// 离线预览只携带页序和账号范围，按需从原下载记录取文件。
data class LocalGallery(val owner: Long, val scope: String, val pages: LocalImagePages)

sealed interface Destination {
    data class Detail(val work: Work) : Destination
    data class Listing(val query: Query) : Destination
    data class Viewer(val work: Work, val page: Int = 0, val downloaded: LocalGallery? = null) : Destination
    data class Reader(val id: Long, val source: String = "", val title: String = "", val toEnd: Boolean = false) : Destination
    data object Downloads : Destination
    data object ReverseSearch : Destination
    data class Settings(val section: String = "") : Destination
    data object AddAccount : Destination
    data object Disclaimer : Destination
}

enum class BrowsePage {
    SEARCH, STORED, BOOKMARKS, USER_WORKS, USER_BOOKMARKS, USER_FOLLOWING, BOOKMARK_USERS, NOTIFICATIONS,
    WATCHLIST, NOVEL_SERIES, MANGA_SERIES, ARTICLES, COMIC, FANBOX, RANKING, FEED,
}

private val artistLists = mapOf(
    Kind.ILLUST to UserList.ILLUSTRATIONS,
    Kind.MANGA to UserList.MANGA,
)

// 关注时间线也使用 USER_WORKS。只有明确指定种类的公开作品列表能独立打开。
fun Query.artistList(): UserList? {
    if (feed != Feed.USER_WORKS || id <= 0L || this != Query(feed, id = id, contentType = contentType)) return null
    return artistLists.values.firstOrNull { it.content == contentType }
}

fun Query.page(tab: MainTab? = null): BrowsePage = when (feed) {
    Feed.SEARCH, Feed.SEARCH_NOVELS, Feed.SEARCH_USERS -> BrowsePage.SEARCH
    Feed.LATER, Feed.HISTORY -> BrowsePage.STORED
    Feed.BOOKMARKS -> if (id > 0) BrowsePage.USER_BOOKMARKS else BrowsePage.BOOKMARKS
    Feed.BOOKMARK_NOVELS -> BrowsePage.BOOKMARKS
    Feed.USER_WORKS -> if (tab == null && artistList() != null) BrowsePage.USER_WORKS else BrowsePage.FEED
    Feed.FOLLOWING_USERS -> if (id > 0) BrowsePage.USER_FOLLOWING else BrowsePage.FEED
    Feed.BOOKMARK_USERS -> BrowsePage.BOOKMARK_USERS
    Feed.NOTIFICATIONS -> BrowsePage.NOTIFICATIONS
    // 小说首页的追更是内嵌频道，从资料库进入才打开独立追更页。
    Feed.WATCH_NOVELS, Feed.WATCH_MANGA -> if (tab == MainTab.NOVEL) BrowsePage.FEED else BrowsePage.WATCHLIST
    Feed.SERIES -> BrowsePage.NOVEL_SERIES
    Feed.MANGA_SERIES -> BrowsePage.MANGA_SERIES
    Feed.ARTICLES -> BrowsePage.ARTICLES
    Feed.FANBOX -> BrowsePage.FANBOX
    Feed.COMIC -> BrowsePage.COMIC
    in rankingBoards -> BrowsePage.RANKING
    else -> BrowsePage.FEED
}

fun detailPage(id: Long, kind: Kind) =
    Destination.Detail(Work(id, kind, "", Creator(if (kind == Kind.USER) id else 0, "")))

open class PageActions(val back: () -> Unit = {}, val navigate: (Destination) -> Unit) {
    fun openList(feed: Feed, id: Long = 0) = navigate(Destination.Listing(Query(feed, id = id)))
    fun openDetail(id: Long, kind: Kind) {
        if (id > 0) navigate(detailPage(id, kind))
    }
    fun openWork(item: Work) {
        when (item.kind) {
            Kind.SERIES -> if (item.novelSeries) openSeries(item.id) else openMangaSeries(item.id)
            Kind.COMIC -> openComicWork(item.id)
            Kind.FANBOX -> openFanboxPost(item.id.toString())
            else -> navigate(Destination.Detail(item))
        }
    }

    fun openIllust(id: Long) = openDetail(id, Kind.ILLUST)
    fun openNovel(id: Long) = openDetail(id, Kind.NOVEL)
    fun openUser(id: Long) = openDetail(id, Kind.USER)
    fun openAuthor(author: Creator, from: Kind = Kind.USER) {
        if (author.id <= 0) return
        val list = artistLists[from]
        if (list == null) navigate(Destination.Detail(Work(author.id, Kind.USER, author.name, author, author.avatar)))
        else navigate(Destination.Listing(Query(list.feed, id = author.id, contentType = list.content)))
    }
    fun openSeries(id: Long) = openList(Feed.SERIES, id)
    fun openMangaSeries(id: Long) = openList(Feed.MANGA_SERIES, id)
    fun openBookmarkUsers(id: Long) = openList(Feed.BOOKMARK_USERS, id)
    fun openComicWork(id: Long) = openList(Feed.COMIC, id)
    fun openComicSearch() = navigate(Destination.Listing(Query(Feed.COMIC, target = "search")))
    fun openFanboxPost(post: String) =
        navigate(Destination.Listing(Query(Feed.FANBOX, text = post, id = post.toLongOrNull() ?: 0)))
    fun openNotificationGroup(id: Long, title: String?) =
        navigate(Destination.Listing(Query(Feed.NOTIFICATIONS, text = title.orEmpty(), id = id)))
    fun openViewer(work: Work, page: Int = 0) = navigate(Destination.Viewer(work, page))
    fun openReader(id: Long) = navigate(Destination.Reader(id))

    fun replaceReader(id: Long, toEnd: Boolean, title: String = "") =
        fromReader(Destination.Reader(id, title = title, toEnd = toEnd))

    fun openNovelFromReader(id: Long, seed: Work? = null) {
        val novel = seed?.takeIf { it.isNovel && it.id == id }
        fromReader(if (novel == null) detailPage(id, Kind.NOVEL) else Destination.Detail(novel))
    }

    protected open fun fromReader(target: Destination) = navigate(target)

    fun openDownloads() = navigate(Destination.Downloads)
    fun openBlocked() = navigate(Destination.Settings("blocked"))
    fun addAccount() = navigate(Destination.AddAccount)
    fun openNetwork() = navigate(Destination.Settings("network"))
    fun openDisclaimer() = navigate(Destination.Disclaimer)
    fun search(text: String = "", type: TagType = TagType.ILLUST) =
        navigate(Destination.Listing(Query(type.search.feed, text = text)))
    fun searchIllustTag(tag: String) = search(tag)
    fun searchNovelTag(tag: String) = search(tag, TagType.NOVEL)
}
