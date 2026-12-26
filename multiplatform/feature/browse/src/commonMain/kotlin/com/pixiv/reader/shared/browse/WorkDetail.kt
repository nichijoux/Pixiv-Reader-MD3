package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.detail.state.DetailController
import com.pixiv.reader.core.detail.state.DetailSeries
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.detail.state.RelatedWorks
import com.pixiv.reader.core.detail.state.detailType
import com.pixiv.reader.core.ui.component.detail.DetailControls
import com.pixiv.reader.core.ui.component.detail.DetailWithComments
import com.pixiv.reader.core.common.config.Tour
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.download.NovelExports
import com.pixiv.reader.core.ui.component.input.CompactFilterChip
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.onboarding.ui.IllustDetailTourHost
import com.pixiv.reader.feature.onboarding.ui.NovelDetailTourHost
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun WorkDetail(
    seed: Work,
    close: () -> Unit,
    onRelated: ((Work) -> Unit)? = null,
    onSeries: ((Work) -> Unit)? = null,
) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val account by app.accounts.state.collectAsState()
    fun enabled(tour: Tour) = seed.allowedBy(prefs) && tour.visible(prefs.seenTours, account.active != null)
    when {
        seed.kind == Kind.FANBOX -> FanboxScreen(Query(Feed.FANBOX, id = seed.id), close)
        seed.isNovel -> NovelDetailTourHost(enabled(Tour.NOVEL), { app.completeTour(Tour.NOVEL) }) {
            DetailContent(seed, close, onRelated, onSeries)
        }
        seed.isImage -> IllustDetailTourHost(enabled(Tour.ILLUST), { app.completeTour(Tour.ILLUST) }) {
            DetailContent(seed, close, onRelated, onSeries)
        }
        else -> DetailContent(seed, close, onRelated, onSeries)
    }
}

@Composable
private fun DetailContent(seed: Work, close: () -> Unit, onRelated: ((Work) -> Unit)?, onSeries: ((Work) -> Unit)?) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val session by app.accounts.state.collectAsState()
    val target by rememberUpdatedState(seed)
    val controller = key(app.catalog, session.generation, session.connectionVersion) {
        val scope = rememberCoroutineScope()
        remember {
            val related = RelatedWorks<Work>(scope, Work::id, { filter, item ->
                item.isImage && filter.accepts(Query(Feed.RELATED), item)
            }) { id, cursor ->
                val page = app.catalog.fetch(Query(Feed.RELATED, id = id), cursor)
                PageBatch(page.items, page.cursor)
            }
            DetailController<Work>(
                scope, 0, seed.detailType, fetch = { app.catalog.detail(target) }, project = { it },
                rememberVisit = { item -> app.runTask { app.library.remember(item) } },
                loadSeries = { work, id ->
                    val page = app.catalog.fetch(Query(if (work.isNovel) Feed.SERIES else Feed.MANGA_SERIES, id = id))
                    DetailSeries(page.watched, if (work.isNovel) page.items.distinctBy { it.id } else emptyList())
                },
                progress = { app.library.readingPlace(it, "")?.percentage },
                related = related, bind = { if (it != null) app.update(it) },
                allowExtras = { it.allowedBy(app.library.preferences.value) },
            )
        }
    }
    val result by key(controller) { controller.state.collectAsState() }
    val state = result.takeIf { it.id == seed.id && it.type == seed.detailType } ?: DetailSnapshot<Work>(seed.id, seed.detailType)
    val loaded = state.work
    val failed = state.error != null
    val filter = remember(prefs) { prefs.feedFilter(Query(Feed.RELATED)) }
    LaunchedEffect(controller, seed.key, filter) {
        controller.switchTo(seed.id, seed.detailType)
        controller.related?.filter(filter)
    }
    var menu by remember(seed.key, session.generation) { mutableStateOf(false) }
    var favorite by remember(seed.key, session.generation) { mutableStateOf(false) }
    var download by remember(seed.key, session.generation) { mutableStateOf(false) }
    val work = app.shown(loaded ?: seed)
    val blocked = !work.allowedBy(prefs)
    val book = work.isNovel
    val exports = if (book && !blocked) rememberNovelExports(work.id, work.seriesId) else NovelExports()
    val content = book || work.isImage
    val inPane = onRelated != null && content
    if (work.kind == Kind.USER) {
        UserScreen(work, state, controller::reload, close)
        return
    }
    val listState = rememberLazyListState()
    val watching = app.watchState(work.seriesId, book, state.series?.watching == true)
    val author = work.creator
    val controls = DetailControls(
        work.bookmarked, app.busy(work), app.privateBookmark(work), author.followed,
        author.id <= 0 || author.id == session.active?.uid || app.busy("follow:${author.id}"), watching,
        bookmark = { app.bookmark(work, !work.bookmarked, prefs.privateFavorites) },
        edit = { favorite = true }, follow = { app.follow(author) },
        toggleWatch = { work.seriesId?.let { app.watch(it, book, !watching.isOn) } },
    )
    DetailWithComments(
        work.key, openComments = {},
        comments = { onClose -> CommentPane(work, inline = onRelated != null, onClose = onClose) },
    ) { showComments ->
        if (favorite) BookmarkDialog(work) { favorite = false }
        if (download) {
            if (work.isNovel) NovelExportSheet(work, exports, seriesPage = false) { download = false }
            else DownloadDialog(work) { download = false }
        }
        LaunchedEffect(work.key, work.bookmarked) {
            if (!blocked && content && work.bookmarked) app.loadBookmarkPrivacy(work)
        }
        if (content && !blocked) {
            if (book) NovelDetail(
                work, state, seed, controls, listState, exports, onRelated, onSeries, close,
                onDownload = { download = true }, onComments = showComments, onRetry = controller::reload,
            ) else IllustrationDetail(
                work, state, controls, requireNotNull(controller.related), onRelated, showComments, close, controller::reload,
            )
            return@DetailWithComments
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                if (!inPane) {
                    Row(Modifier.fillMaxWidth().padding(end = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                        BackButton(close)
                        Text(stringResource(when {
                            book -> Res.string.novel_title
                            else -> Res.string.illust_title
                        }), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Box {
                            Action(Icons.Filled.MoreVert, Res.string.illust_cd_more) { menu = true }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (content && !blocked) DropdownMenuItem(text = { Text(stringResource(Res.string.desktop_bookmark_options)) },
                                    onClick = { menu = false; favorite = true })
                                work.link?.let { url ->
                                    DropdownMenuItem(text = { Text(stringResource(Res.string.card_action_copy_link)) }, onClick = {
                                        menu = false
                                        app.runTask { app.actions.copy(url); app.message(Res.string.desktop_copy_ok) }
                                    })
                                    DropdownMenuItem(text = { Text(stringResource(Res.string.desktop_browser)) }, onClick = {
                                        menu = false
                                        app.runTask { app.actions.openLink(url) }
                                    })
                                }
                            }
                        }
                    }
                }
                if (blocked) {
                    Feedback(Res.string.content_filtered_empty)
                    return@Column
                }
                if (loaded == null && !failed) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) {
                    TextButton(onClick = controller::reload) { Text(stringResource(Res.string.detail_load_retry)) }
                }
                LazyColumn(Modifier.weight(1f).widthIn(max = 760.dp).align(Alignment.CenterHorizontally), state = listState,
                    contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    if (work.cover != null || work.pages.isNotEmpty()) item {
                        val image = Modifier.fillMaxWidth().heightIn(max = 540.dp).clip(AppShapes.large)
                            .clickable { app.navigate(Destination.Viewer(work)) }
                        Box(Modifier.fillMaxWidth(), Alignment.Center) {
                            PixivImage(work.pages.firstOrNull()?.takeIf(String::isNotBlank) ?: work.cover, image,
                                work.title, ContentScale.Fit, showProgress = true)
                        }
                    }
                    item {
                        SelectionContainer {
                            Text(work.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                Byline(work.creator, large = true)
                            }
                            val author = work.creator
                            if (author.id > 0 && author.id != session.active?.uid) {
                                FilledTonalButton(onClick = { app.follow(author) }, enabled = !app.busy("follow:${author.id}")) {
                                    Text(stringResource(if (author.followed) Res.string.following else Res.string.follow))
                                }
                            }
                        }
                    }
                    if (work.tags.isNotEmpty()) item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus)) {
                            work.tags.forEach { tag ->
                                CompactFilterChip("#$tag", false, { app.navigate(Destination.Listing(Query(
                                    Feed.SEARCH, text = tag))) })
                            }
                        }
                    }
                    if (work.caption.isNotBlank()) item {
                        SelectionContainer { Text(work.caption, style = MaterialTheme.typography.bodyMedium) }
                    }
                    work.seriesId?.let { series -> item { SeriesLink(work, series) } }
                }
            }
        }
    }
}

@Composable
internal fun SeriesLink(work: Work, series: Long) {
    val app = LocalApp.current
    val watching = app.watchState(series, work.isNovel)
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { app.navigate(Destination.Listing(Query(
            if (work.isNovel) Feed.SERIES else Feed.MANGA_SERIES, id = series))) }, modifier = Modifier.weight(1f)) {
            Text(work.seriesTitle ?: stringResource(Res.string.user_section_series))
        }
        TextButton(onClick = { app.watch(series, work.isNovel, !watching.isOn) }, enabled = !watching.inFlight) {
            Text(stringResource(if (watching.isOn) Res.string.desktop_unwatch else Res.string.desktop_follow_series))
        }
    }
}

internal fun AppUi.openDetail(id: Long, kind: Kind) {
    if (id > 0) navigate(Destination.Detail(Work(id, kind, "", Creator(if (kind == Kind.USER) id else 0, ""))))
}

internal fun AppUi.openCaptionLink(url: String) {
    actions.resolveLink(url)?.let(navigate) ?: runTask { actions.openLink(url) }
}
