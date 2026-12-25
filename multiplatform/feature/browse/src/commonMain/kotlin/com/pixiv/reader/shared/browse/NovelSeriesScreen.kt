package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import com.pixiv.reader.core.common.download.NovelExports
import com.pixiv.reader.core.ui.component.card.CardAuthor
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.novel.data.NovelExportFormat
import com.pixiv.reader.feature.novel.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun NovelSeriesScreen(state: BrowseState, onOpenChapter: ((Work) -> Unit)? = null) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val q = state.query
    val controller = rememberFeedController(q, prefs, state.results(q))
    val page by controller.collectFeedState()
    val scope = rememberCoroutineScope()
    var download by remember(q, app.catalog) { mutableStateOf<Work?>(null) }
    val menu = remember { WorkMenu() }
    WorkMenuHost(menu)
    LaunchedEffect(controller) { if (!controller.state.value.loaded) controller.load() }
    val series = page.series?.let(app::shown)
    val first = page.items.firstOrNull { it.allowedBy(prefs) }
    val title = series?.title?.takeIf { it.isNotBlank() } ?: first?.seriesTitle ?: stringResource(Res.string.novel_series_title)
    val cover = first?.cover ?: first?.cardCover
    val watching = app.watchState(series?.id, novel = true, initial = series?.bookmarked == true)
    val exports = rememberNovelExports(null, q.id)
    download?.let { work -> NovelExportSheet(work, exports, seriesPage = true) { download = null } }
    Scaffold(
        topBar = {
            if (onOpenChapter == null) BackTopAppBar(title = title, onBack = app.back, singleLineOverflow = TextOverflow.Ellipsis)
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            NovelSeriesListLayout(
                items = page.items,
                key = { it.id },
                isLoading = !page.loaded && !page.error,
                isLoadingMore = page.busy && page.loaded,
                hasMore = page.cursor != null,
                error = if (page.error) stringResource(Res.string.load_more_failed_retry) else null,
                onRetry = { scope.launch { controller.load() } },
                onLoadMore = { scope.launch { controller.load(true) } },
                isWatchlisted = watching.isOn,
                isWatchlisting = watching.inFlight,
                onToggleWatchlist = {
                    if (series != null) app.watch(series.id, novel = true, enabled = !watching.isOn)
                },
                downloading = first == null,
                exportStatus = exports.summary(),
                onDownload = { download = first?.copy(seriesId = q.id, seriesTitle = title) },
                header = if (series == null) null else {
                    {
                        val creator = series.creator
                        NovelSeriesHeaderLayout(
                            title = title,
                            parts = series.pageCount,
                            concluded = series.concluded == true,
                            totalWords = series.wordCount.takeIf { it > 0 }?.let(app.actions::count),
                            author = if (creator.id > 0L) CardAuthor(creator.name, creator.avatar) else null,
                            onOpenAuthor = { app.navigate(Destination.Detail(Work(creator.id, Kind.USER, creator.name, creator))) },
                            caption = {
                                if (series.caption.isNotBlank()) Text(
                                    series.caption, Modifier.padding(top = Spacing.mdPlus),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            coverUrl = cover,
                            onOpenCover = { if (first != null && cover != null) app.navigate(Destination.Viewer(first.copy(cover = cover))) },
                            isAuthorFollowed = creator.followed,
                            isAuthorFollowing = app.busy("follow:${creator.id}"),
                            onToggleFollowAuthor = { app.follow(creator) },
                        )
                    }
                },
            ) { item, modifier ->
                WorkCard(item, menu, prefs.compact, item.blockKey in prefs.blockedWorks, false, false,
                    null, false, onOpenChapter ?: { app.navigate(Destination.Detail(it)) }, modifier)
            }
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
internal fun NovelExportSheet(work: Work, exports: NovelExports, seriesPage: Boolean, close: () -> Unit) {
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
            loadDirectory = { app.catalog.seriesDirectory(requireNotNull(series), prefs) },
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
