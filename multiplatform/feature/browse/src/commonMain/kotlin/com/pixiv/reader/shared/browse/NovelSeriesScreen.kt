package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.common.model.SeriesSession
import com.pixiv.reader.core.common.model.SeriesBatch
import com.pixiv.reader.core.network.novel.ChapterDirectory
import com.pixiv.reader.core.network.novel.acceptsVolume
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalWindowInfo
import com.pixiv.reader.core.common.download.NovelExports
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.pixiv.reader.feature.novel.data.NovelExportFormat
import com.pixiv.reader.feature.novel.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*

@Composable
internal fun rememberSeriesSession(query: Query, directory: ChapterDirectory<Work>? = null): SeriesSession<Work> {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val account by app.accounts.state.collectAsState()
    val filter = remember(prefs, query) { prefs.feedFilter(query) }
    return key(query, app.catalog, account.generation, account.connectionVersion) {
        val scope = rememberCoroutineScope()
        val novel = query.feed == Feed.SERIES
        val session = remember {
            SeriesSession(
                scope, query.id, novel, Work::id,
                accepts = { rules, row -> if (novel) rules.acceptsVolume(row) else rules.accepts(query, row) },
                cover = { it.cover ?: it.cardCover }, directory = directory,
            ) { _, cursor ->
                val page = app.catalog.fetch(query, cursor)
                SeriesBatch(page.series, page.items, page.cursor, watched = page.watched)
            }
        }
        LaunchedEffect(filter) { session.select(query.id, filter) }
        session
    }
}

@Composable
internal fun NovelSeriesScreen(state: BrowseState, onOpenChapter: ((Work) -> Unit)? = null) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val q = state.query
    val account by app.accounts.state.collectAsState()
    val directory = remember(q.id, app.catalog, account.generation, account.connectionVersion) {
        app.catalog.chapterDirectory(q.id)
    }
    val session = rememberSeriesSession(q, directory)
    val detail by key(session) { session.detail.collectAsState() }
    val series = detail?.let(app::shown)
    val author = series?.creator
    val watch = app.watchState(q.id, novel = true, initial = series?.bookmarked == true)
    val exports = rememberNovelExports(null, q.id)
    val menu = remember(q) { WorkMenu() }
    WorkMenuHost(menu)
    key(session) {
        NovelSeriesPage(
            session, app.back.takeIf { onOpenChapter == null }, watch,
            toggleWatch = { app.watch(q.id, novel = true, enabled = !watch.isOn) },
            followed = author?.followed == true, following = author == null || app.busy("follow:${author.id}"),
            toggleFollow = { if (author != null) app.follow(author) },
            onOpenUser = { app.openDetail(it, Kind.USER) },
            onOpenCover = { first, url -> if (first != null) app.navigate(Destination.Viewer(first.copy(cover = url))) },
            characters = app.actions::count, exports = exports,
            download = { first, title, dismiss ->
                if (first != null) {
                    val work = first.copy(seriesId = q.id, seriesTitle = title)
                    NovelExportSheet(work, exports, seriesPage = true, directory = directory, close = dismiss)
                }
            },
        ) { row, modifier ->
            FeedCard(row, menu, prefs, false, null, onOpenChapter ?: { app.navigate(Destination.Detail(it)) }, modifier)
        }
    }
}

@Composable
internal fun rememberNovelExports(novel: Long?, series: Long?): NovelExports {
    val entries = LocalApp.current.downloads.entries
    val states = remember(entries, novel, series) {
        entries.map { it.exportsFor(novel, series) }.distinctUntilChanged()
    }
    val exports by states.collectAsState(remember(entries, novel, series) { entries.value.exportsFor(novel, series) })
    return exports.forSelection(novel, series)
}

@Composable
internal fun NovelExportSheet(
    work: Work, exports: NovelExports, seriesPage: Boolean,
    directory: ChapterDirectory<Work>? = null,
    close: () -> Unit,
) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val series = work.seriesId?.takeIf { it > 0 }
    val rules = prefs.feedFilter(Query(Feed.SERIES))
    key(work.id, series, app.catalog, rules) {
        NovelDownloadLayout(
            isSeriesPage = seriesPage,
            exports = exports,
            partialScope = { chapters -> chapters.sortedBy(Chapter::order).chapterScope() },
            hasSeries = series != null,
            loadDirectory = { directory?.visibleDirectory(prefs) ?: app.catalog.seriesDirectory(requireNotNull(series), prefs) },
            chapterId = Chapter::id,
            chapterLabel = { chapter ->
                PartialChapter(chapter.id, chapter.title, chapter.wordCount.takeIf { it > 0 }?.let(app.actions::count))
            },
            screenHeightDp = LocalWindowInfo.current.containerDpSize.height.value.toInt(),
            onFormat = { format, selection ->
                val suffix = if (format == NovelExportFormat.MARKDOWN) "md" else format.name.lowercase()
                app.runTask {
                    if (selection == null) app.downloads.enqueue(work, suffix)
                    else app.downloads.enqueueSeries(work, suffix, selection.chapters, selection.whole)
                    app.message(Res.string.desktop_queue_added)
                }
                close()
            },
            onDismiss = close,
        )
    }
}
