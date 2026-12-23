package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import com.pixiv.reader.core.ui.component.card.CardAuthor
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.novel.data.NovelExportFormat
import com.pixiv.reader.feature.novel.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun NovelSeriesScreen(state: BrowseState, onOpenChapter: ((Work) -> Unit)? = null) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val q = state.query
    val controller = rememberFeedController(q, prefs, state.results(q))
    val page by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    var download by remember { mutableStateOf<Work?>(null) }
    val menu = remember { WorkMenu() }
    WorkMenuHost(menu)
    LaunchedEffect(controller) { if (!controller.state.value.loaded) controller.load() }
    val series = page.series?.let(app::shown)
    val first = page.items.firstOrNull { it.allowedBy(prefs) }
    val title = series?.title?.takeIf { it.isNotBlank() } ?: first?.seriesTitle ?: stringResource(Res.string.novel_series_title)
    val cover = first?.cover ?: first?.cardCover
    var watched by remember(series?.id) { mutableStateOf(series?.bookmarked == true) }
    var saving by remember { mutableStateOf(false) }
    download?.let { work -> NovelExportSheet(work, seriesPage = true) { download = null } }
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
                            isWatchlisted = watched,
                            isWatchlisting = saving,
                            onToggleWatchlist = {
                                if (!saving) {
                                    saving = true
                                    app.runTask {
                                        try {
                                            app.catalog.watch(series.id, true, !watched)
                                            watched = !watched
                                            app.update(series.copy(bookmarked = watched))
                                        } finally {
                                            saving = false
                                        }
                                    }
                                }
                            },
                            downloading = first == null,
                            onDownload = { download = first?.copy(seriesId = q.id, seriesTitle = title) },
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
internal fun NovelExportSheet(work: Work, seriesPage: Boolean, close: () -> Unit) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val series = work.seriesId?.takeIf { it > 0 }
    var directory by remember(series) { mutableStateOf<SeriesDirectory?>(null) }
    LaunchedEffect(seriesPage, series, prefs) {
        if (seriesPage && series != null) {
            directory = null
            try {
                directory = app.catalog.seriesDirectory(series, prefs)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                app.message(Res.string.desktop_failed)
                close()
            }
        }
    }
    val partial = remember(directory) {
        directory?.chapters.orEmpty().map {
            PartialChapter(it.id, it.title, it.wordCount.takeIf { length -> length > 0 }?.let(app.actions::count))
        }
    }
    NovelDownloadLayout(
        isSeriesPage = seriesPage,
        hasSeries = series != null,
        partialChapters = partial,
        screenHeightDp = LocalWindowInfo.current.containerDpSize.height.value.toInt(),
        onFormat = { format, scope, selected ->
            val suffix = if (format == NovelExportFormat.MARKDOWN) "md" else format.name.lowercase()
            val snapshot = directory
            app.runTask {
                if (scope == NovelDownloadScope.SINGLE) app.downloads.enqueue(work, suffix)
                else {
                    val data = snapshot ?: app.catalog.seriesDirectory(requireNotNull(series), prefs)
                    val all = scope == NovelDownloadScope.SERIES
                    val ids = selected.toSet()
                    val chapters = if (all) data.chapters else data.chapters.filter { it.id in ids }
                    if (chapters.isEmpty()) {
                        app.message(Res.string.novel_export_series_empty)
                        return@runTask
                    }
                    app.downloads.enqueueSeries(work, suffix, chapters, all && !data.filtered)
                }
                app.message(Res.string.desktop_queue_added)
            }
            close()
        },
        onDismiss = close,
    )
}
