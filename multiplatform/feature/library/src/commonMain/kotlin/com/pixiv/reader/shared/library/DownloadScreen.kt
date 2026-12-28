package com.pixiv.reader.shared.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.data.ExportSnapshot
import com.pixiv.reader.core.data.resolveOriginalLinks
import com.pixiv.reader.core.common.download.downloadFormat
import com.pixiv.reader.core.common.download.matchesDownloadQuery
import com.pixiv.reader.core.ui.component.card.DownloadBadge
import com.pixiv.reader.core.common.model.ListWindow
import com.pixiv.reader.feature.user.state.downloadFormats
import com.pixiv.reader.feature.user.state.DownloadFilter
import com.pixiv.reader.feature.user.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Download.tab get() = if (work.isNovel) DownloadFilter.NOVEL else DownloadFilter.ILLUST
private val Download.format get() = downloadFormat(key.format)
private val localBooks = setOf("PIXIV", "DOCX")

private fun DownloadListFilter.select(entries: List<Download>) =
    selectRows(entries, Download::state, { it.key.format }) { row, query ->
        with(row.work) { matchesDownloadQuery(query, title, creator.name, creator.id, seriesTitle) }
    }

@Composable
fun DownloadScreen(card: @Composable (Download, DownloadBadge, (@Composable () -> Unit)?, () -> Unit) -> Unit) {
    val app = LocalApp.current
    val items by app.downloads.entries.collectAsState()
    var review by remember(app) { mutableStateOf<DownloadFileReview?>(null) }
    val batches by app.downloads.batches.collectAsState()
    val grouped = remember(items) { items.groupBy { it.tab } }
    val formats = remember(items) {
        downloadFormats(items, { if (it.work.isNovel) "novel" else "illust" }, { it.format })
    }
    DownloadsPage(
        formats = formats,
        batches = batches,
        pages = app,
        onCancelBatch = { app.runTask { app.downloads.cancelBatch(it) } },
        onRetryBatch = { app.runTask { app.downloads.retryBatch(it) } },
        onDismissBatch = { app.runTask { app.downloads.dismissBatch(it) } },
        links = { filter, visible -> ExportLinks(grouped[DownloadFilter.ILLUST].orEmpty(), filter, visible) },
        page = { tab, filter, _ ->
            remember(tab, filter, grouped) {
                val selected = filter.select(grouped[tab].orEmpty())
                ListWindow(selected, selected.size, hasMore = false)
            }
        },
        itemKey = { it.key.toString() },
        row = { it.downloadRow(batches) },
        title = { it.work.title },
        removeMessage = { stringResource(Res.string.desktop_remove_download) },
        progress = { item ->
            val live = app.downloads.progress(item.key)?.collectAsState()
            ((live?.value ?: item.progress) * 100).roundToInt()
        },
        onRetry = { app.runTask { app.downloads.retry(it.key, it) } },
        onRemove = { row, cancel, deleteFiles ->
            app.runTask(if (cancel) Res.string.desktop_failed else Res.string.downloads_delete_failed) {
                if (cancel) app.downloads.cancel(row.key, row)
                else review = app.downloads.forget(row.key, row, deleteFiles)
            }
        },
        published = { it.state == "done" && (it.key.format == "original" || !it.files.firstOrNull().isNullOrBlank()) },
        localBooks = localBooks,
        seed = Download::work,
        openBook = { app.navigate(Destination.Reader(it.key.id, it.files.first(), it.work.title)) },
        openGallery = { item ->
            app.runTask(Res.string.downloads_open_failed) {
                val pages = item.imagePages()
                if (pages.missing) {
                    app.message(Res.string.offline_image_missing)
                    return@runTask
                }
                val slot = app.library.position(item.key.id, item.key.imageSource)
                val gallery = LocalGallery(item.owner, item.key.scope, pages)
                app.navigate(Destination.Viewer(item.work, pages.restore(slot.coerceIn(0, Int.MAX_VALUE - 1) + 1), gallery))
            }
        },
        openFile = { item -> app.runTask(Res.string.downloads_open_failed) { app.actions.openFile(item.files.first()) } },
        card = card,
    )
    review?.let { pending ->
        ConfirmDialog(
            title = stringResource(Res.string.desktop_review_download),
            confirmText = stringResource(Res.string.common_delete),
            reserveActionSpace = true,
            bodyContent = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    TabletText(stringResource(Res.string.desktop_review_download_message), style = MaterialTheme.typography.bodyMedium)
                    pending.paths.forEach { TabletText(it, style = MaterialTheme.typography.bodySmall) }
                }
            },
            onDismiss = { review = null },
            onConfirm = {
                review = null
                app.runTask(Res.string.downloads_delete_failed, pending.confirm)
            },
        )
    }
}

internal fun downloadLinkRequest(
    save: Boolean,
    entries: List<Download>,
    filter: DownloadListFilter,
    current: () -> Boolean,
): LinkSelection<Download> = LinkSelection(save, entries, filter, current, DownloadListFilter::select) {
    it.copy(work = it.work.copy(originals = it.work.originals.orEmpty().toList()))
}

internal fun Download.exportSnapshot(): ExportSnapshot {
    require(key.type == "illust" && validTarget())
    return ExportSnapshot(key.target, work.pageCount, work.originals, work.cover)
}

@Composable
private fun ExportLinks(entries: List<Download>, filter: DownloadListFilter, visible: Boolean) {
    val app = LocalApp.current
    val label = stringResource(Res.string.desktop_save_links)
    DownloadLinksMenu(
        visible = visible,
        prepare = { save ->
            prepareDownloadLinks(app.connectionCheck()) { current -> downloadLinkRequest(save, entries, filter, current) }
        },
        collect = { targets, current ->
            withContext(Dispatchers.Default) {
                resolveOriginalLinks(targets, current, Download::exportSnapshot) { item ->
                    if (item.key.target.type == "ugoira") listOf(app.catalog.animation(item.key.id).zip)
                    else app.catalog.detail(item.work).takeIf { it.id == item.key.id && it.isImage }?.originals.orEmpty()
                }
            }
        },
        send = { result, save ->
            app.runTask(Res.string.downloads_export_links_failed) {
                val text = result.text()
                if (save) app.actions.exportLinks(text) else app.actions.copy(text)
            }
        },
        onFailure = { app.message(Res.string.downloads_export_links_failed) },
        shareLabel = label,
        confirmLabel = label,
    )
}
