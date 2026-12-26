package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.interaction.BatchOperation
import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.interaction.SelectionBatch
import com.pixiv.reader.core.ui.component.input.PageSelection
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditorLayout
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.SelectionBatchBar
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.bookmark.RemoveBookmarksDialog
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun rememberWorkSelection(enabled: Boolean, query: Query, results: Results): WorkSelection? {
    if (!enabled) return null
    val prefs by LocalApp.current.library.preferences.collectAsState()
    val controller = rememberFeedController(query, prefs, results)
    return remember(controller) { WorkSelection(controller) }
}

internal class WorkSelection(
    val controller: FeedController,
    val selected: PageSelection<Long> = PageSelection(),
) {
    fun toggle(work: Work) = selected.toggle(work.id)
}

@Composable
internal fun BatchControls(
    query: Query,
    selection: WorkSelection,
    leave: () -> Unit,
    refresh: () -> Unit,
) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val library by app.library.preferences.collectAsState()
    val saved = query.feed == Feed.BOOKMARKS || query.feed == Feed.BOOKMARK_NOVELS
    val feed by selection.controller.collectFeedState()
    val items = feed.items
    val selected = items.filter { it.id in selection.selected.keys }
    val all = items.isNotEmpty() && selected.size == items.size
    var operation by remember(selection) { mutableStateOf<BatchOperation?>(null) }
    var draft by remember(selection) { mutableStateOf(BookmarkDraft(if (saved) query.privateOnly else library.privateFavorites)) }
    var needsRefresh by remember(selection) { mutableStateOf(false) }
    DisposableEffect(selection) {
        onDispose { if (needsRefresh) refresh() }
    }
    var job by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }

    fun confirm(action: BatchOperation) {
        if (selection.selected.running || selected.isEmpty()) return
        operation = null
        selection.selected.running = true
        progress = 0f
        val targets = selected.associateBy { it.key }
        val batch = SelectionBatch(targets.keys, action, app::interactionVersion)
        val submitted = draft
        job = scope.launch {
            val finished = mutableSetOf<String>()
            try {
                val result = batch.run(
                    bookmarked = { app.shown(targets.getValue(it)).bookmarked },
                    onProgress = { key, retry, done, total ->
                        if (!retry) finished += key
                        progress = done.toFloat() / total
                    },
                ) { key, enabled ->
                    val work = app.shown(targets.getValue(key))
                    if (enabled == null) {
                        app.downloads.enqueue(work, if (work.isNovel) "pixiv" else "original")
                    } else {
                        app.saveBookmark(work, enabled, enabled && submitted.privateOnly, if (enabled) submitted.tags else emptyList())
                        if (saved) needsRefresh = true
                    }
                }
                val complete = result.failed.isEmpty()
                app.message(if (complete) Res.string.desktop_batch_done else Res.string.desktop_batch_remaining)
                if (complete) leave()
            } finally {
                selection.selected.keys -= finished.map { targets.getValue(it).id }.toSet()
                selection.selected.running = false
                job = null
            }
        }
    }
    if (selection.selected.running) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.weight(1f))
            TextButton(onClick = { job?.cancel() }) { Text(stringResource(Res.string.common_cancel)) }
        }
        return
    }
    SelectionBatchBar(selected.size, all, {
        selection.selected.toggleAll(items.mapTo(linkedSetOf()) { it.id })
    }, leave, onDownload = { operation = BatchOperation.DOWNLOAD },
        onAddBookmarks = if (saved) null else ({ operation = BatchOperation.ADD }),
        onEditBookmarks = if (saved) ({ operation = BatchOperation.EDIT }) else null,
        onRemoveBookmarks = if (saved) ({ operation = BatchOperation.REMOVE }) else null)
    operation?.let { action ->
        if (action == BatchOperation.EDIT || action == BatchOperation.ADD) {
            val privateOnly = draft.privateOnly
            var choices by remember(privateOnly) { mutableStateOf(emptyList<String>()) }
            var loading by remember(privateOnly) { mutableStateOf(true) }
            LaunchedEffect(privateOnly) {
                try {
                    choices = app.catalog.bookmarkTags(selected.firstOrNull()?.isNovel == true, privateOnly)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // 无法读取目录时仍可创建标签。
                } finally {
                    loading = false
                }
            }
            BookmarkEditorLayout(
                visible = true, privateOnly = privateOnly, savedTags = draft.tags,
                allTags = (choices + draft.tags).distinct(), tagsLoading = loading, saving = selection.selected.running,
                onDismiss = { operation = null },
                onRestrictChange = { draft = draft.copy(privateOnly = it) },
                onToggleTag = { draft = draft.toggle(it) },
                onCreateTag = { draft = draft.create(it) },
                onConfirm = { confirm(action) },
                warningHint = if (action == BatchOperation.EDIT) stringResource(Res.string.bookmark_batch_overwrite_hint) else null,
            )
        } else if (action == BatchOperation.REMOVE) {
            RemoveBookmarksDialog(
                count = selected.size,
                onDismiss = { operation = null },
                onConfirm = { confirm(action) },
            )
        } else {
            ConfirmDialog(
                title = stringResource(Res.string.action_download), confirmText = stringResource(Res.string.common_confirm),
                confirmEnabled = selected.isNotEmpty(), variant = ConfirmDialogVariant.NEUTRAL,
                onDismiss = { operation = null }, onConfirm = { confirm(action) },
            ) {
                Text(stringResource(Res.string.select_mode_count, selected.size))
                Text(stringResource(if (selected.firstOrNull()?.isNovel == true) {
                    Res.string.desktop_offline_read
                } else Res.string.desktop_images))
            }
        }
    }
}
