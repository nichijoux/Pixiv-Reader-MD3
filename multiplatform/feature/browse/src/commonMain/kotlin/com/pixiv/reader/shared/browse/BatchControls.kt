package com.pixiv.reader.shared.browse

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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

@Composable
internal fun rememberWorkSelection(enabled: Boolean, query: Query, results: Results): WorkSelection? {
    if (!enabled) return null
    val prefs by LocalApp.current.library.preferences.collectAsState()
    val controller = rememberFeedController(query, prefs, results)
    return remember(controller) { WorkSelection(controller) }
}

internal class WorkSelection(val controller: FeedController) {
    val keys = mutableStateMapOf<String, Boolean>()
    var running by mutableStateOf(false)

    fun toggle(work: Work) {
        if (running) return
        if (keys.remove(work.key) == null) keys[work.key] = true
    }
}

private enum class Operation { ADD, EDIT, REMOVE, DOWNLOAD }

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
    val feed by selection.controller.state.collectAsState()
    val items = feed.items
    val selected = items.filter { it.key in selection.keys }
    val all = items.isNotEmpty() && selected.size == items.size
    var operation by remember { mutableStateOf<Operation?>(null) }
    var tags by remember { mutableStateOf(emptyList<String>()) }
    var privateOnly by remember { mutableStateOf(if (saved) query.privateOnly else library.privateFavorites) }
    var job by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }

    fun confirm(action: Operation) {
        if (selection.running || selected.isEmpty()) return
        operation = null
        selection.running = true
        progress = 0f
        val labels = tags
        job = scope.launch {
            var failures = 0
            try {
                selected.forEachIndexed { index, seed ->
                    ensureActive()
                    try {
                        val work = app.shown(seed)
                        when (action) {
                            Operation.DOWNLOAD -> app.downloads.enqueue(work, if (work.isNovel) "pixiv" else "original")
                            Operation.REMOVE -> app.saveBookmark(work, false, false, emptyList())
                            Operation.EDIT -> app.saveBookmark(work, true, privateOnly, labels)
                            Operation.ADD -> if (!work.bookmarked) app.saveBookmark(work, true, privateOnly, labels)
                        }
                        selection.keys.remove(seed.key)
                    } catch (e: CancellationException) { throw e } catch (_: Exception) {
                        failures++
                    }
                    progress = (index + 1f) / selected.size
                }
                app.message(if (failures == 0) Res.string.desktop_batch_done else Res.string.desktop_batch_remaining)
                if (failures == 0) leave()
            } finally {
                if (saved && action != Operation.DOWNLOAD) refresh()
                selection.running = false
                job = null
            }
        }
    }
    if (selection.running) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.weight(1f))
            TextButton(onClick = { job?.cancel() }) { Text(stringResource(Res.string.common_cancel)) }
        }
        return
    }
    SelectionBatchBar(selected.size, all, {
        selection.keys.clear()
        if (!all) items.forEach { selection.keys[it.key] = true }
    }, leave, onDownload = { operation = Operation.DOWNLOAD },
        onAddBookmarks = if (saved) null else ({ operation = Operation.ADD }),
        onEditBookmarks = if (saved) ({ operation = Operation.EDIT }) else null,
        onRemoveBookmarks = if (saved) ({ operation = Operation.REMOVE }) else null)
    operation?.let { action ->
        if (action == Operation.EDIT || action == Operation.ADD) {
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
                visible = true, privateOnly = privateOnly, savedTags = tags,
                allTags = (choices + tags).distinct(), tagsLoading = loading, saving = selection.running,
                onDismiss = { operation = null },
                onRestrictChange = { privateOnly = it },
                onToggleTag = { tags = if (it in tags) tags - it else tags + it },
                onCreateTag = { label ->
                    val name = label.trim()
                    if (name.isNotBlank() && name !in tags) tags = tags + name
                },
                onConfirm = { confirm(action) },
                warningHint = if (action == Operation.EDIT) stringResource(Res.string.bookmark_batch_overwrite_hint) else null,
            )
        } else if (action == Operation.REMOVE) {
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
