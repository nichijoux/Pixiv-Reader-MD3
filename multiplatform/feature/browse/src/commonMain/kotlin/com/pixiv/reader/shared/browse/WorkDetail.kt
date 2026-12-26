package com.pixiv.reader.shared.browse

import com.pixiv.reader.feature.illust.WorkControls
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.detail.state.DetailController
import com.pixiv.reader.core.detail.state.DetailSeries
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.detail.state.RelatedWorks
import com.pixiv.reader.core.detail.state.detailType
import com.pixiv.reader.core.ui.component.detail.DetailWithComments
import com.pixiv.reader.core.common.config.Tour
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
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
    val filter = remember(prefs) { prefs.feedFilter(Query(Feed.RELATED)) }
    LaunchedEffect(controller, seed.key, filter) {
        controller.switchTo(seed.id, seed.detailType)
        controller.related?.filter(filter)
    }
    val work = app.shown(loaded ?: seed)
    if (work.kind == Kind.USER) {
        UserScreen(work, state, controller::reload, close)
        return
    }
    if (!work.allowedBy(prefs)) {
        FilteredWork(work, close, onRelated != null)
        return
    }
    val list = rememberLazyListState()
    val actions = key(controller, seed.key) {
        val scope = rememberCoroutineScope()
        remember { WorkControls(app.controls, { app.library.preferences.value.privateFavorites }, app.catalog::bookmarkTags, scope = scope) }
    }
    LaunchedEffect(actions, loaded, seed) {
        actions.bind(loaded ?: seed)
    }
    DetailWithComments(
        work.key, openComments = {},
        comments = { onClose -> CommentPane(work, inline = onRelated != null, onClose = onClose) },
    ) { showComments ->
        actions.Editor()
        val controls = actions.controls(state.series?.watching == true)
        if (work.isNovel) {
            val exports = rememberNovelExports(work.id, work.seriesId)
            NovelDetail(
                work, state, seed, controls, list, exports, onRelated, onSeries, close, showComments, controller::reload,
            )
        } else IllustrationDetail(
            work, state, controls, requireNotNull(controller.related), onRelated, showComments, close, controller::reload,
        )
    }
}

@Composable
private fun FilteredWork(work: Work, close: () -> Unit, inline: Boolean) {
    val app = LocalApp.current
    var menu by remember(work.key) { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (!inline) {
                Row(Modifier.fillMaxWidth().padding(end = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    BackButton(close)
                    Text(
                        stringResource(if (work.isNovel) Res.string.novel_title else Res.string.illust_title),
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Box {
                        Action(Icons.Filled.MoreVert, Res.string.illust_cd_more) { menu = true }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false },
                            shape = AppShapes.large, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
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

            Feedback(Res.string.content_filtered_empty)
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

internal fun AppUi.openCaptionLink(url: String) {
    actions.resolveLink(url)?.let(navigate) ?: runTask { actions.openLink(url) }
}
