package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.network.novel.SeriesSelection
import com.pixiv.reader.core.common.model.SeriesSession
import com.pixiv.reader.core.common.model.SeriesBatch
import com.pixiv.reader.core.network.novel.ChapterDirectory
import com.pixiv.reader.core.network.novel.acceptsVolume
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.download.NovelExports
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
    val exports = rememberNovelExports(null, q.id)
    key(session) {
        NovelSeriesPage(
            session, app.back.takeIf { onOpenChapter == null }, app.controls,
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
            FeedCard(row, prefs, false, null, onOpenChapter ?: app::openWork, modifier)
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
            onFormat = { format, selection ->
                app.enqueueBook(work, format.extension, selection)
                close()
            },
            onDismiss = close,
        )
    }
}

internal fun AppUi.enqueueBook(work: Work, format: String, selection: SeriesSelection<Chapter>?) {
    runTask {
        if (selection == null) downloads.enqueue(work, format)
        else downloads.enqueueSeries(work, format, selection.chapters, selection.whole)
        message(Res.string.desktop_queue_added)
    }
}
