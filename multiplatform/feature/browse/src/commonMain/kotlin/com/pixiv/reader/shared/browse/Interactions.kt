package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.interaction.BookmarkEdits
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditorLayout
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun BookmarkDialog(work: Work, close: () -> Unit) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val current = app.shown(work)
    val edits = remember(app, work.blockKey) {
        BookmarkEdits({ work.blockKey }, app::interactionVersion).apply {
            begin(current.bookmarked, prefs.privateFavorites, app.bookmarkWrites.confirmed.value[work.blockKey])
        }
    }
    val session by app.accounts.state.collectAsState()
    val state by edits.state.collectAsState()
    val draft = state.draft
    var tags by remember(edits, draft.privateOnly) { mutableStateOf(emptyList<String>()) }
    var loading by remember(edits, draft.privateOnly) { mutableStateOf(true) }
    LaunchedEffect(edits, session.connectionVersion) {
        try {
            edits.restore {
                val details = app.catalog.bookmarkDetails(current)
                BookmarkDraft(details.privateOnly, details.tags)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            app.message(Res.string.desktop_failed)
            close()
        }
    }
    LaunchedEffect(edits, draft.privateOnly, state.ready, session.connectionVersion) {
        if (!state.ready) return@LaunchedEffect
        val version = app.interactionVersion()
        loading = true
        try {
            val loaded = app.catalog.bookmarkTags(current.isNovel, draft.privateOnly)
            if (edits.current && app.interactionVersion() == version) tags = loaded
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // 目录加载失败时保留作品原标签和手工新建标签的能力。
        } finally {
            loading = false
        }
    }
    key(edits) {
        val scope = rememberCoroutineScope()
        BookmarkEditorLayout(
            visible = true,
            privateOnly = draft.privateOnly,
            savedTags = draft.tags,
            allTags = (tags + draft.tags).distinct(),
            tagsLoading = !state.ready || loading,
            saving = state.saving || !state.ready,
            onDismiss = { if (!state.saving) close() },
            onRestrictChange = { privateOnly -> edits.change { it.copy(privateOnly = privateOnly) } },
            onToggleTag = { name -> edits.change { it.toggle(name) } },
            onCreateTag = { name -> edits.change { it.create(name) } },
            onConfirm = {
                scope.launch {
                    try {
                        val consume = edits.save { app.saveBookmark(current, true, it.privateOnly, it.tags) }
                        if (consume) close()
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        app.message(Res.string.desktop_failed)
                    }
                }
            },
        )
    }
}

@Composable
internal fun DownloadDialog(work: Work, close: () -> Unit) {
    val app = LocalApp.current
    val formats = when {
        work.isNovel -> listOf("pixiv")
        work.kind == Kind.UGOIRA -> listOf("original", "zip", "gif", "mp4")
        else -> listOf("original")
    }
    var selected by remember { mutableStateOf(formats.first()) }
    val preferences by app.library.preferences.collectAsState()
    val series = work.seriesId?.takeIf { work.isNovel && it > 0 }
    var scope by remember { mutableIntStateOf(0) }
    val rules = preferences.feedFilter(Query(Feed.SERIES))
    var directory by remember(series, rules, app.catalog) { mutableStateOf<SeriesDirectory?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val chosen = remember(work.id, rules, app.catalog) { mutableStateMapOf<Long, Boolean>() }
    LaunchedEffect(series, rules, app.catalog, scope != 0, attempt) {
        if (series == null || scope == 0 || directory != null) return@LaunchedEffect
        failed = false
        try {
            val data = app.catalog.seriesDirectory(series, preferences)
            ensureActive()
            if (data.chapters.any { it.id == work.id }) chosen[work.id] = true
            directory = data
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            ensureActive()
            failed = true
        }
    }
    val chapters = directory?.chapters.orEmpty()
    val chosenIds = if (scope == 2) chosen.filterValues { it }.keys else null
    val selection = directory?.select(chosenIds, Chapter::id)
    val selectedChapters = selection?.chapters.orEmpty()
    ConfirmDialog(title = stringResource(Res.string.desktop_download_as), variant = ConfirmDialogVariant.NEUTRAL,
        confirmEnabled = scope == 0 || selectedChapters.isNotEmpty(),
        confirmText = stringResource(Res.string.action_download), onDismiss = close, onConfirm = {
            app.runTask {
                if (scope == 0) app.downloads.enqueue(work, selected)
                else if (selection != null) app.downloads.enqueueSeries(work, selected, selection.chapters, selection.whole)
                else return@runTask
                app.message(Res.string.desktop_queue_added)
            }
            close()
        }) {
        if (series != null) {
            PillSegmentedRow(listOf(0 to Res.string.novel_download_scope_single,
                1 to if (directory?.filtered == true) Res.string.novel_download_visible_chapters else Res.string.novel_download_scope_series,
                2 to Res.string.novel_download_scope_partial), scope, { scope = it })
        }
        LazyColumn(Modifier.heightIn(max = 360.dp)) {
            if (scope != 0) item {
                when {
                    failed -> TextButton(onClick = { attempt++ }) { Text(stringResource(Res.string.detail_load_retry)) }
                    directory == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    chapters.isEmpty() -> Text(stringResource(Res.string.novel_export_series_empty))
                    else -> {
                        Text(stringResource(Res.string.novel_download_select_hint, selectedChapters.size, chapters.size))
                        if (directory?.filtered == true) Text(stringResource(Res.string.desktop_series_filtered))
                    }
                }
            }
            items(formats) { format ->
                Row(Modifier.fillMaxWidth().clickable { selected = format },
                verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(format == selected, { selected = format })
                    Text(when (format) {
                        "original" -> stringResource(Res.string.desktop_images)
                        "pixiv" -> stringResource(Res.string.desktop_offline_read)
                        "zip" -> stringResource(Res.string.desktop_archive)
                        else -> format.uppercase()
                    })
                }
            }
            if (scope == 2) items(chapters, key = { it.id }) { chapter ->
                val checked = chosen[chapter.id] == true
                Row(Modifier.fillMaxWidth().clickable { chosen[chapter.id] = !checked }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked, { chosen[chapter.id] = it })
                    Text(chapter.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
