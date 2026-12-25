package com.pixiv.reader.shared.browse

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
import com.pixiv.reader.core.ui.component.layout.DetailCommentsTransition
import com.pixiv.reader.core.ui.component.text.CaptionLayout
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.novel.ui.novelIntroStyle
import com.pixiv.reader.feature.onboarding.ui.IllustDetailTourHost
import com.pixiv.reader.feature.onboarding.ui.NovelDetailTourHost
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import com.pixiv.reader.core.detail.state.DetailSelection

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
        seed.kind == Kind.FANBOX -> FanboxPostPage(seed.id.toString(), inline = false, onBack = close)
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
    val selection = remember(session.generation) { DetailSelection(seed.id, seed.kind.name) }
    var loaded by remember(seed.key, session.generation) { mutableStateOf<Work?>(null) }
    var failed by remember(seed.key) { mutableStateOf(false) }
    var retry by remember(seed.key) { mutableIntStateOf(0) }
    var comments by remember(seed.key) { mutableStateOf(false) }
    var menu by remember(seed.key, session.generation) { mutableStateOf(false) }
    var favorite by remember(seed.key, session.generation) { mutableStateOf(false) }
    var download by remember(seed.key, session.generation) { mutableStateOf(false) }
    val work = app.shown(loaded ?: seed)
    val blocked = !work.allowedBy(prefs)
    val book = work.isNovel
    val exports = if (book && !blocked) rememberNovelExports(work.id, work.seriesId) else NovelExports()
    val content = book || work.isImage
    val inPane = onRelated != null && content
    LaunchedEffect(selection, seed.key, retry, app.catalog, session.connectionVersion) {
        selection.switchTo(seed.id, seed.kind.name)
        failed = false
        selection.load(
            fetch = { id ->
                app.catalog.detail(seed).also {
                    require(it.id == id && (it.kind == seed.kind || it.isImage && seed.isImage))
                }
            },
            show = { detail, _ ->
                loaded = detail
                app.update(detail)
            },
            failed = { failed = true },
        )
    }
    LaunchedEffect(loaded, blocked) {
        val item = loaded ?: return@LaunchedEffect
        if (!blocked) app.runTask {
            app.library.remember(item)
        }
    }
    if (work.kind == Kind.USER) {
        UserScreen(work, failed, { retry++ }, close)
        return
    }
    val listState = rememberLazyListState()
    DetailCommentsTransition(
        showComments = comments,
        onCloseComments = { comments = false },
        comments = { onClose -> CommentPane(work, inline = onRelated != null, onClose = onClose) },
    ) {
        if (favorite) BookmarkDialog(work) { favorite = false }
        if (download) {
            if (work.isNovel) NovelExportSheet(work, exports, seriesPage = false) { download = false }
            else DownloadDialog(work) { download = false }
        }
        LaunchedEffect(work.key, work.bookmarked) {
            if (!blocked && content && work.bookmarked) app.loadBookmarkPrivacy(work)
        }
        if (work.isImage && !blocked && (!failed || loaded != null)) {
            IllustrationDetail(
                work = work,
                loaded = loaded != null,
                onRelated = onRelated,
                onComments = { comments = true },
                onBookmarkOptions = { favorite = true },
                onClose = close,
            )
            return@DetailCommentsTransition
        }
        if (book && !blocked && !failed && (loaded != null || seed.cover != null)) {
            NovelDetail(
                work, listState, exports, loaded = loaded != null, seedCover = seed.cardCover ?: seed.cover,
                onRelated = onRelated, onSeries = onSeries, onClose = close, onDownload = { download = true },
                onComments = { comments = true }, onBookmarkOptions = { favorite = true },
            )
            return@DetailCommentsTransition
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
                if (content) {
                    when {
                        failed && loaded == null -> Feedback(Res.string.detail_load_retry, retry = { retry++ })
                        loaded != null -> Feedback(Res.string.detail_load_retry, retry = { retry++ })
                        else -> Feedback(Res.string.novel_title, loading = true)
                    }
                    return@Column
                }
                if (loaded == null && !failed) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) {
                    TextButton(onClick = { retry++ }) { Text(stringResource(Res.string.detail_load_retry)) }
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

@Composable
internal fun WorkCaption(work: Work, expandable: Boolean) {
    val caption = work.captionHtml ?: work.caption
    if (caption.isBlank()) return
    val app = LocalApp.current
    CaptionLayout(
        work.key, caption, expandable,
        style = if (work.isNovel) novelIntroStyle() else MaterialTheme.typography.bodyMedium,
        expandLabel = stringResource(if (work.isNovel) Res.string.novel_intro_expand else Res.string.detail_expand),
        collapseLabel = stringResource(if (work.isNovel) Res.string.novel_intro_collapse else Res.string.detail_collapse),
        onOpenIllust = { app.openDetail(it, Kind.ILLUST) },
        onOpenNovel = { app.openDetail(it, Kind.NOVEL) },
        onOpenUser = { app.openDetail(it, Kind.USER) },
        onOpenUrl = { url ->
            app.actions.resolveLink(url)?.let(app.navigate) ?: app.runTask { app.actions.openLink(url) }
        },
    )
}
