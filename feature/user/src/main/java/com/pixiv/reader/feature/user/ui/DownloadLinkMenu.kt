package com.pixiv.reader.feature.user.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.pixiv.reader.core.data.DownloadLinks
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.matchesDownloadQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun DownloadListFilter.select(entries: List<DownloadEntryEntity>) =
    selectRows(entries, DownloadEntryEntity::status, DownloadEntryEntity::format, DownloadEntryEntity::matchesDownloadQuery)

internal fun DownloadLinkRequest(
    share: Boolean,
    entries: List<DownloadEntryEntity>,
    filter: DownloadListFilter,
    current: () -> Boolean = { true },
) = LinkSelection(share, entries, filter, current, DownloadListFilter::select)

@Composable
internal fun DownloadLinkMenu(
    visible: Boolean,
    connectionCheck: () -> () -> Boolean,
    snapshot: suspend () -> List<DownloadEntryEntity>,
    filter: DownloadListFilter,
    collect: suspend (List<DownloadEntryEntity>, () -> Boolean) -> DownloadLinks,
    notify: (String, NotificationType) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val failure = { notify(resources.getString(R.string.downloads_export_links_failed), NotificationType.Error) }
    DownloadLinksMenu(
        visible = visible,
        prepare = { share ->
            val current = connectionCheck()
            withContext(Dispatchers.Default) { DownloadLinkRequest(share, snapshot(), filter, current) }
        },
        collect = collect,
        send = { links, share ->
            if (!context.sendDownloadLinks(links.urls, share)) {
                failure()
            } else if (!share) {
                notify(resources.getString(R.string.downloads_export_links_copied, links.urls.size), NotificationType.Success)
            }
        },
        onFailure = failure,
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
