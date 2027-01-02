package com.pixiv.reader.feature.bookmark

import com.pixiv.reader.core.ui.component.input.PageSelection
import com.pixiv.reader.core.ui.component.actions.WorkCards
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.shared.WorkEntry
import com.pixiv.reader.core.interaction.BatchResult
import com.pixiv.reader.core.download.selectedWorks
import com.pixiv.reader.feature.discover.state.SearchSession
import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.core.interaction.WorkBatch
import com.pixiv.reader.core.ui.theme.Spacing
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.model.optional
import com.pixiv.reader.core.interaction.BatchOperation
import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditorLayout
import com.pixiv.reader.core.ui.component.input.SelectionBatchBar
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
internal fun <T : WorkEntry> WorkCards<T, *>.SearchBatchBar(
    search: SearchSession<T>,
    page: SearchType,
    selection: PageSelection<Long>,
    visible: Set<Long>,
    items: List<T>,
    ownerBatch: WorkBatch?,
    report: suspend (BatchResult<Long>) -> Unit,
    shown: (Work) -> Work,
    editTags: Boolean,
    enqueue: ((Set<Long>) -> Unit)?,
    download: (suspend (Work) -> Unit)?,
    downloadHint: String?,
) {
    val quick = checkNotNull(session).quick
    val relations = quick.relations
    // Android 的批次随 ViewModel 保留，窗口内临时多选则随本次选择释放。
    val batch = ownerBatch ?: run {
        val scope = rememberCoroutineScope()
        val operation = remember(selection, relations) { WorkBatch(scope, relations::interactionVersion) }
        DisposableEffect(operation) { onDispose { operation.cancel() } }
        operation
    }
    val loadTags: (suspend (Boolean) -> List<String>)? =
        if (editTags) ({ quick.tags(page == SearchType.NOVEL, it) }) else null

    fun submit(action: BatchOperation, ids: Set<Long>, draft: BookmarkDraft) {
        val targets = selectedWorks(items, ids) { it.work.id }
        relations.submitBatch(
            batch, action, ids, if (loadTags == null) BookmarkDraft(quick.defaultPrivate()) else draft,
            target = { shown(targets.getValue(it).work) },
            initial = { targets.getValue(it).confirmedBookmark }, download = download,
            onRemaining = { remaining ->
                if (search.selection.value === selection) {
                    if (remaining.isEmpty()) search.exitSelection() else selection.keys = remaining
                }
            },
            onResult = report,
        )
    }
    BookmarkBatchBar(
        selection, visible, saved = null, defaultPrivate = quick.defaultPrivate(), loadTags = loadTags,
        leave = search::exitSelection, batch = batch, downloadHint = downloadHint,
        onDownload = when {
            enqueue != null && page == SearchType.ILLUST -> ({ ids -> enqueue(ids); search.exitSelection() })
            download != null -> ({ ids -> submit(BatchOperation.DOWNLOAD, ids, BookmarkDraft(false)) })
            else -> null
        },
        onConfirm = ::submit,
    )
}

@Composable
fun BookmarkBatchBar(
    selection: PageSelection<Long>,
    visible: Set<Long>,
    saved: BookmarkQuery?,
    defaultPrivate: Boolean,
    loadTags: (suspend (Boolean) -> List<String>)? = null,
    leave: () -> Unit,
    onDownload: ((Set<Long>) -> Unit)?,
    batch: WorkBatch,
    downloadHint: String? = null,
    onConfirm: (BatchOperation, Set<Long>, BookmarkDraft) -> Unit,
) {
    var operation by remember(selection) { mutableStateOf<BatchOperation?>(null) }
    var draft by remember(selection) { mutableStateOf(BookmarkDraft(saved?.privateOnly ?: defaultPrivate)) }
    val progress by batch.progress.collectAsState()
    LaunchedEffect(selection, progress != null) { selection.running = progress != null }
    if (progress != null) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
            LinearProgressIndicator(progress = { progress ?: 0f }, modifier = Modifier.weight(1f))
            TextButton(onClick = batch::cancel) { Text(stringResource(Res.string.common_cancel)) }
        }
        return
    }
    val targets = remember(selection.keys, visible) { selection.keys.intersect(visible) }
    fun choose(action: BatchOperation) {
        if (selection.running || targets.isEmpty()) return
        if (action == BatchOperation.ADD && loadTags == null) onConfirm(action, targets, draft)
        else operation = action
    }
    var confirmDownload by remember(selection) { mutableStateOf(false) }
    if (confirmDownload && onDownload != null && downloadHint != null) {
        ConfirmDialog(
            title = stringResource(Res.string.action_download), confirmText = stringResource(Res.string.common_confirm),
            confirmEnabled = targets.isNotEmpty(), variant = ConfirmDialogVariant.NEUTRAL,
            onDismiss = { confirmDownload = false },
            onConfirm = {
                confirmDownload = false
                onDownload(targets)
            },
        ) {
            Text(stringResource(Res.string.select_mode_count, targets.size))
            Text(downloadHint)
        }
    }
    SelectionBatchBar(
        selectedCount = targets.size,
        allSelected = visible.isNotEmpty() && targets.size == visible.size,
        onToggleSelectAll = { selection.toggleAll(visible) },
        onDownload = onDownload?.let { download -> {
            if (downloadHint != null) confirmDownload = true else if (!selection.running) download(targets)
        } },
        onAddBookmarks = if (saved == null) ({ choose(BatchOperation.ADD) }) else null,
        onEditBookmarks = if (saved != null) ({ choose(BatchOperation.EDIT) }) else null,
        onRemoveBookmarks = if (saved != null) ({ choose(BatchOperation.REMOVE) }) else null,
        onExit = leave,
    )
    val action = operation ?: return
    fun confirm() {
        if (!selection.running && targets.isNotEmpty()) {
            if (action == BatchOperation.REMOVE) operation = null
            onConfirm(action, targets, draft)
        }
    }
    if (action == BatchOperation.REMOVE) {
        RemoveBookmarksDialog(targets.size, ::confirm) { operation = null }
    } else {
        val privateOnly = draft.privateOnly
        var choices by remember(selection, privateOnly) { mutableStateOf(emptyList<String>()) }
        var loading by remember(selection, privateOnly) { mutableStateOf(true) }
        LaunchedEffect(selection, privateOnly) {
            // 目录失败仍可手工输入，切换隐私后不显示旧目录。
            choices = optional { loadTags?.invoke(privateOnly) }.orEmpty()
            loading = false
        }
        BookmarkEditorLayout(
            visible = true, privateOnly = privateOnly, savedTags = draft.tags,
            allTags = (choices + draft.tags).distinct(), tagsLoading = loading, saving = selection.running,
            onDismiss = { if (!selection.running) operation = null },
            onRestrictChange = { draft = draft.copy(privateOnly = it) },
            onToggleTag = { draft = draft.toggle(it) },
            onCreateTag = { draft = draft.create(it) },
            onConfirm = ::confirm,
            warningHint = if (action == BatchOperation.EDIT) stringResource(Res.string.bookmark_batch_overwrite_hint) else null,
        )
    }
}
