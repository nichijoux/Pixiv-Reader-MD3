package com.pixiv.reader.shared.library

import androidx.compose.runtime.*
import com.pixiv.reader.core.data.DownloadLinks
import com.pixiv.reader.core.data.ExportSnapshot
import com.pixiv.reader.core.data.resolveOriginalLinks
import com.pixiv.reader.core.data.selectLinks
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
        file == null || item.state != "done" -> navigate(Destination.Detail(item.work))
        key.format == "original" -> runTask(Res.string.downloads_open_failed) {
            val page = library.position(key.id, key.imageSource)
            navigate(Destination.Viewer(item.work, page, item))
        }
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
        links = { filter -> ExportLinks(grouped[DownloadFilter.ILLUST].orEmpty(), filter) },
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

private class ExportRequest(val save: Boolean, val entries: List<Download>, val filter: DownloadListFilter)

@Composable
private fun ExportLinks(entries: List<Download>, filter: DownloadListFilter) {
    val app = LocalApp.current
    var expanded by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<ExportRequest?>(null) }
    val label = stringResource(Res.string.desktop_save_links)
    DownloadLinksAction(expanded, false, { expanded = it }, { save ->
        expanded = false
        pending = ExportRequest(save, entries.toList(), filter)
    }, label)
    val request = pending ?: return
    var all by remember(request) { mutableStateOf(false) }
    val selectedAll = all
    var links by remember(request, selectedAll) { mutableStateOf<DownloadLinks?>(null) }
    LaunchedEffect(request, selectedAll) {
        val targets = if (selectedAll) request.entries else request.filter.select(request.entries)
        links = resolveOriginalLinks(
            targets,
            id = { it.work.id },
            type = { if (it.work.kind == Kind.UGOIRA && it.key.format != "original") "ugoira" else "illust" },
            cover = { it.work.cover?.takeIf { url -> url.startsWith("https://") && '\n' !in url && '\r' !in url } },
            extract = {
                val index = it.key.scope.takeIf(String::isNotBlank)?.let { scope -> scope.toInt() }
                require(index == null || index in 0 until it.work.pageCount)
                val urls = if (it.key.format == "original" && it.work.originals.size == it.work.pageCount) {
                    it.work.originals.selectLinks(index)
                } else emptyList()
                ExportSnapshot(index, urls)
            },
        ) {
            if (it.work.kind == Kind.UGOIRA && it.key.format != "original") listOf(app.catalog.animation(it.work.id).zip)
            else app.catalog.detail(it.work).originals
        }
    }
    DownloadLinksDialog(
        links = links,
        share = request.save,
        active = request.filter.active,
        includeAll = selectedAll,
        onChange = { all = it },
        onConfirm = {
            val urls = links?.urls.orEmpty()
            if (pending === request && selectedAll == all && urls.isNotEmpty()) {
                pending = null
                app.runTask(Res.string.downloads_export_links_failed) {
                    val text = urls.joinToString("\n")
                    if (request.save) app.actions.exportLinks(text) else app.actions.copy(text)
                }
            }
        },
        onDismiss = { pending = null },
        shareLabel = label,
    )
}
