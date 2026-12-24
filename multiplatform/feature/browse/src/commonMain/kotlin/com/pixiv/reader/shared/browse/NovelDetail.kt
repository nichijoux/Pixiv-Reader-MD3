package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.component.layout.computeDetailActionBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.rememberBottomBarAutoHideController
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.novel.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun NovelDetail(
    work: Work,
    list: LazyListState,
    loaded: Boolean,
    seedCover: String?,
    onRelated: ((Work) -> Unit)?,
    onSeries: ((Work) -> Unit)?,
    onClose: () -> Unit,
    onDownload: () -> Unit,
    onComments: () -> Unit,
    onBookmarkOptions: () -> Unit,
) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val session by app.accounts.state.collectAsState()
    val series = work.seriesId
    var percent by remember(work.id) { mutableIntStateOf(0) }
    LaunchedEffect(app.library, work.id) {
        try {
            percent = app.library.readingPlace(work.id, "")?.percentage ?: 0
        } catch (e: CancellationException) { throw e } catch (_: Exception) { percent = 0 }
    }
    var chapters by remember(series) { mutableStateOf(emptyList<Work>()) }
    var watched by remember(series) { mutableStateOf(false) }
    var watching by remember(series) { mutableStateOf(false) }
    LaunchedEffect(series, app.catalog, prefs.hideAdult, prefs.hideAi, prefs.mutedTags, prefs.blockedUsers, prefs.blockedWorks) {
        if (series == null) return@LaunchedEffect
        try {
            val page = app.catalog.fetch(Query(Feed.SERIES, id = series))
            chapters = page.items.filter { it.isNovel && it.allowedBy(prefs) }.distinctBy { it.id }
            watched = page.watched == true
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            chapters = emptyList()
        }
    }
    val chapterLabels = remember(chapters, app.actions, prefs.language) {
        chapters.map { NovelChapterInfo(it.id, it.title, app.actions.count(it.wordCount), app.actions.count(it.favorites)) }
    }
    val author = work.creator
    val menu = remember { WorkMenu() }
    WorkMenuHost(menu)
    val controller = rememberBottomBarAutoHideController()
    val style = LocalBottomNavBarStyle.current
    LaunchedEffect(work.key, style) { controller.show() }
    val downloads by app.downloads.entries.collectAsState()
    val inProgress = downloads.any { it.work.key == work.key && (it.state == "queued" || it.state == "running") }
    val openSeries: (Long) -> Unit = { id ->
        if (onSeries == null) app.navigate(Destination.Listing(Query(Feed.SERIES, id = id)))
        else onSeries(Work(id, Kind.SERIES, work.seriesTitle.orEmpty(), work.creator, novelSeries = true))
    }
    BoxWithConstraints(Modifier.fillMaxSize().nestedScroll(controller.connection)) {
        NovelDetailLayout(
            useTabletLayout = maxWidth >= TABLET_WIDTH_DP.dp && onRelated == null,
            tocMaxHeight = maxHeight * NOVEL_TOC_MAX_HEIGHT_FRACTION,
            seriesNovels = chapterLabels,
            seriesId = series,
            currentNovelId = work.id,
            onOpenSeries = openSeries,
            onOpenNovel = { id ->
                chapters.firstOrNull { it.id == id && id != work.id }?.let { chapter ->
                    if (onRelated == null) app.navigate(Destination.Detail(chapter)) else onRelated(chapter)
                }
            },
            onBack = onClose.takeIf { onRelated == null },
            listState = list,
            bottomContentPadding = Spacing.lg + computeDetailActionBarBottomPadding(style) +
                WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            banner = { height ->
                NovelBannerLayout(height, Modifier.contextMenu(loaded) { menu.actions = work }) {
                    val preview = seedCover?.takeIf { !loaded || it != work.cover }
                    if (preview != null) PixivImage(preview, Modifier.fillMaxSize(), null, ContentScale.Crop)
                    if (loaded) PixivImage(work.cover, Modifier.fillMaxSize(), work.title, ContentScale.Crop,
                        transparent = preview != null)
                }
            },
        ) { expandable ->
            if (!loaded) {
                NovelInfoSkeleton()
            } else {
                NovelHeaderLayout(
                    id = work.id,
                    title = work.title,
                    publishDate = work.date.take(10),
                    authorId = author.id.takeIf { it > 0L },
                    authorName = author.name,
                    avatar = author.avatar,
                    words = app.actions.count(work.wordCount),
                    favorites = app.actions.count(work.favorites),
                    views = app.actions.count(work.views),
                    allTags = work.tags,
                    onOpenUser = { app.navigate(Destination.Detail(Work(it, Kind.USER, author.name, author, author.avatar))) },
                    isAuthorFollowed = author.followed,
                    isAuthorFollowing = author.id <= 0 || author.id == session.active?.uid || app.busy("follow:${author.id}"),
                    onToggleFollowAuthor = { app.follow(author) },
                    onSearchTag = { app.navigate(Destination.Listing(Query(Feed.SEARCH_NOVELS, text = it))) },
                ) {
                    WorkCaption(work, expandable)
                }
                NovelActions(
                    exportStatus = null,
                    onRead = { app.navigate(Destination.Reader(work.id, title = work.title)) },
                    progressPercentage = percent,
                )
                if (series != null && chapters.isEmpty()) {
                    TextButton(onClick = { openSeries(series) }) { Text(stringResource(Res.string.novel_series_view_all)) }
                }
            }
        }
        if (loaded) NovelActionBar(
            novelId = work.id,
            seriesId = series,
            privacy = when {
                app.privateBookmark(work) -> BookmarkPrivacy.PRIVATE
                work.bookmarked -> BookmarkPrivacy.PUBLIC
                else -> BookmarkPrivacy.NONE
            },
            isBookmarking = app.busy(work.key),
            isWatchlisted = watched,
            isWatchlisting = watching,
            downloading = inProgress,
            onBookmark = { app.bookmark(work, !work.bookmarked, prefs.privateFavorites) },
            onBookmarkLongClick = onBookmarkOptions,
            onWatchlist = {
                if (series != null && !watching) {
                    watching = true
                    app.runTask {
                        try {
                            app.catalog.watch(series, true, !watched)
                            watched = !watched
                        } finally { watching = false }
                    }
                }
            },
            onDownload = onDownload,
            onDownloadLongClick = { menu.download = work },
            onComments = onComments,
            visible = controller.isVisible,
            style = style,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}
