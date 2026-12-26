package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.download.selectedWorks
import com.pixiv.reader.core.interaction.WorkBatch
import com.pixiv.reader.feature.bookmark.BookmarkBatchBar
import com.pixiv.reader.core.interaction.BatchOperation
import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.ui.component.input.PageSelection
import androidx.compose.runtime.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

internal suspend fun AppUi.enqueueSelection(work: Work) {
    downloads.enqueue(work, if (work.isNovel) "pixiv" else "original")
}

@Composable
internal fun downloadHint(novel: Boolean) =
    stringResource(if (novel) Res.string.desktop_offline_read else Res.string.desktop_images)

@Composable
internal fun BatchControls(
    controller: FeedController,
    selection: PageSelection<Long>,
    leave: () -> Unit,
) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val library by app.library.preferences.collectAsState()
    val feed by controller.collectFeedState()
    val items = feed.items
    val novel = items.firstOrNull()?.isNovel == true
    val batch = remember(selection) { WorkBatch(scope, app::interactionVersion) }
    DisposableEffect(batch) { onDispose { batch.cancel() } }
    fun submit(action: BatchOperation, ids: Set<Long>, draft: BookmarkDraft) {
        val targets = selectedWorks(items, ids, Work::id)
        batch.start(
            ids, action, draft, known = { app.shown(targets.getValue(it)).bookmarked },
            apply = { id, enabled, edit ->
                val work = app.shown(targets.getValue(id))
                if (enabled == null) app.enqueueSelection(work)
                else app.saveBookmark(work, enabled, edit.privateOnly, edit.tags)
            },
            onRemaining = { selection.keys = it },
        ) { result ->
            val complete = result.failed.isEmpty()
            app.message(if (complete) Res.string.desktop_batch_done else Res.string.desktop_batch_remaining)
            if (complete) leave()
        }
    }
    BookmarkBatchBar(
        selection, items.mapTo(linkedSetOf()) { it.id }, saved = null, defaultPrivate = library.privateFavorites,
        loadTags = { app.catalog.bookmarkTags(novel, it) },
        leave = leave, batch = batch, downloadHint = downloadHint(novel),
        onDownload = { submit(BatchOperation.DOWNLOAD, it, BookmarkDraft(false)) },
        onConfirm = ::submit,
    )
}
