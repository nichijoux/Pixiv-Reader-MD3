package com.pixiv.reader.feature.user.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.pixiv.reader.core.data.DownloadLinks
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.feature.user.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 打开确认框时固定原始列表和筛选条件，后台下载状态变化不得改变用户确认的范围。
internal class DownloadLinkRequest(
    val share: Boolean,
    entries: List<DownloadEntryEntity>,
    val filter: DownloadListFilter,
) {
    private val entries = entries.toList()

    fun targets(includeAll: Boolean = false) = if (includeAll) entries else filter.select(entries)
}

@Composable
internal fun DownloadLinkMenu(
    snapshot: suspend () -> List<DownloadEntryEntity>,
    filter: DownloadListFilter,
    collect: suspend (List<DownloadEntryEntity>) -> DownloadLinks,
    notify: (String, NotificationType) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<DownloadLinkRequest?>(null) }
    fun open(share: Boolean) {
        expanded = false
        if (opening) return
        opening = true
        scope.launch {
            try {
                pending = withContext(Dispatchers.Default) { DownloadLinkRequest(share, snapshot(), filter) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notify(resources.getString(R.string.downloads_export_links_failed), NotificationType.Error)
            } finally {
                opening = false
            }
        }
    }
    DownloadLinksAction(expanded, opening, { expanded = it }, ::open)

    val request = pending ?: return
    var includeAll by remember(request) { mutableStateOf(false) }
    val selectedAll = includeAll
    var result by remember(request, selectedAll) { mutableStateOf<DownloadLinks?>(null) }
    LaunchedEffect(request, selectedAll) {
        result = collect(withContext(Dispatchers.Default) { request.targets(selectedAll) })
    }
    val links = result
    DownloadLinksDialog(
        links = links,
        share = request.share,
        active = request.filter.active,
        includeAll = includeAll,
        onChange = { includeAll = it },
        onConfirm = {
            if (pending === request && includeAll == selectedAll && links != null && links.urls.isNotEmpty()) {
                pending = null
                if (!context.sendDownloadLinks(links.urls, request.share)) {
                    notify(resources.getString(R.string.downloads_export_links_failed), NotificationType.Error)
                } else if (!request.share) {
                    notify(resources.getString(R.string.downloads_export_links_copied, links.urls.size), NotificationType.Success)
                }
            }
        },
        onDismiss = { pending = null },
    )
}

private fun Context.sendDownloadLinks(urls: List<String>, share: Boolean): Boolean = runCatching {
    val text = urls.joinToString("\n")
    if (share) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.downloads_export_links_title)))
    } else {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("pixiv_urls", text))
    }
}.isSuccess
