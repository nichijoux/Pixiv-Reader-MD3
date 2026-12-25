package com.pixiv.reader.shared.library

import androidx.compose.runtime.*
import com.pixiv.reader.core.data.ExportSnapshot
import com.pixiv.reader.core.data.resolveOriginalLinks
import com.pixiv.reader.core.common.download.downloadFormat
import com.pixiv.reader.core.common.download.matchesDownloadQuery
import com.pixiv.reader.core.ui.component.card.DownloadBadge
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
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
private fun Download.percent() = (progress * 100).roundToInt().coerceIn(0, 100)

private fun DownloadListFilter.select(entries: List<Download>) =
    selectRows(entries, Download::state, { it.key.format }) { row, query ->
        with(row.work) { matchesDownloadQuery(query, title, creator.name, creator.id, seriesTitle) }
    }

private fun AppUi.openDownload(item: Download) {
    val key = item.key
    val file = item.files.firstOrNull()
    when {
        key.format == "original" && item.state == "done" -> runTask(Res.string.downloads_open_failed) {
            val pages = item.imagePages()
            if (pages.missing) {
                message(Res.string.offline_image_missing)
                return@runTask
            }
            val slot = library.position(key.id, key.imageSource)
            navigate(Destination.Viewer(item.work, pages.restore(slot.coerceIn(0, Int.MAX_VALUE - 1) + 1), item))
        }
        file.isNullOrBlank() || item.state != "done" -> navigate(Destination.Detail(item.work))
        key.format in setOf("pixiv", "txt", "md", "epub", "docx") ->
            navigate(Destination.Reader(key.id, file, item.work.title))
        else -> runTask(Res.string.downloads_open_failed) { actions.openFile(file) }
    }
}

@Composable
fun DownloadScreen(card: @Composable (Download, DownloadBadge, (@Composable () -> Unit)?, () -> Unit) -> Unit) {
    val app = LocalApp.current
    val items by app.downloads.entries.collectAsState()
    val batches by app.downloads.batches.collectAsState()
    var removing by remember { mutableStateOf<Download?>(null) }
    val grouped = remember(items) { items.groupBy { it.tab } }
    val formats = remember(grouped) {
        DownloadFilter.entries.associateWith { tab -> grouped[tab].orEmpty().map { it.format }.distinct().sorted() }
    }
    val retry: (Download) -> Unit = { app.runTask { app.downloads.retry(it.key, it) } }
    val remove: (Download) -> Unit = { removing = it }
    DownloadsLayout(
        formats = formats,
        onBack = app.back,
        banner = {
            val retryBatch: (Long) -> Unit = { app.runTask { app.downloads.retryBatch(it) } }
            BatchDownloadBannerList(
                batches = batches,
                onCancel = { app.runTask { app.downloads.cancelBatch(it) } },
                onRetryFailed = retryBatch,
                onResumePaused = retryBatch,
                onDismiss = { app.runTask { app.downloads.dismissBatch(it) } },
            )
        },
        links = { filter, visible -> ExportLinks(grouped[DownloadFilter.ILLUST].orEmpty(), filter, visible) },
    ) { tab, filter, reset ->
        val selected = remember(tab, filter, grouped) { filter.select(grouped[tab].orEmpty()) }
        if (filter.active && selected.isEmpty()) FilteredDownloadsEmpty(reset) else when (tab) {
            DownloadFilter.ILLUST -> IllustDownloadGrid(
                entries = selected,
                key = { it.key.toString() },
                row = { it.downloadRow(batches) },
                progress = { it.percent() },
                hasMore = false, loadingMore = false, onLoadMore = {},
                onRetry = retry, onDelete = remove,
            ) { entry, badge ->
                card(entry, badge, null) { app.openDownload(entry) }
            }
            DownloadFilter.NOVEL -> NovelDownloadColumn(
                entries = selected,
                key = { it.key.toString() },
                row = { it.downloadRow(batches) },
                progress = { it.percent() },
                hasMore = false, loadingMore = false, onLoadMore = {},
                onRetry = retry, onDelete = remove,
            ) { entry ->
                card(entry, DownloadBadge.None, {
                    DownloadFormatBadge(entry.format)
                }) { app.openDownload(entry) }
            }
        }
    }
    removing?.let { row ->
        val cancel = row.downloadRow(batches).canCancel
        val title = if (cancel) Res.string.update_action_cancel_download else Res.string.downloads_delete_title
        ConfirmDialog(
            title = stringResource(title),
            message = if (cancel) row.work.title else stringResource(Res.string.desktop_remove_download),
            confirmText = stringResource(if (cancel) Res.string.update_action_cancel_download else Res.string.common_delete),
            onDismiss = { removing = null },
            onConfirm = {
                removing = null
                app.runTask {
                    if (cancel) app.downloads.cancel(row.key, row) else app.downloads.forget(row.key, row)
                }
            },
        )
    }
}

internal fun downloadLinkRequest(
    save: Boolean,
    entries: List<Download>,
    filter: DownloadListFilter,
    current: () -> Boolean,
): LinkSelection<Download> {
    val frozen = entries.map { it.copy(work = it.work.copy(originals = it.work.originals.orEmpty().toList())) }
    return LinkSelection(save, frozen, filter, current, DownloadListFilter::select)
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
            val current = app.connectionCheck()
            withContext(Dispatchers.Default) { downloadLinkRequest(save, entries, filter, current) }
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
                val text = result.urls.joinToString("\n")
                if (save) app.actions.exportLinks(text) else app.actions.copy(text)
            }
        },
        onFailure = { app.message(Res.string.downloads_export_links_failed) },
        shareLabel = label,
        confirmLabel = label,
    )
}
