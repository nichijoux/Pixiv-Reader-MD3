package com.pixiv.reader.feature.user.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.pixiv.reader.core.data.DownloadLinks
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.ui.R as UiR
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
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
    Box {
        IconButton(onClick = { expanded = true }, enabled = !opening) {
            Icon(Icons.Filled.Link, contentDescription = stringResource(R.string.downloads_export_links_title))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = AppShapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.downloads_export_links_copy)) },
                leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                onClick = { open(share = false) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.downloads_export_links_share)) },
                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                onClick = { open(share = true) },
            )
        }
    }

    val request = pending ?: return
    var includeAll by remember(request) { mutableStateOf(false) }
    val selectedAll = includeAll
    var result by remember(request, selectedAll) { mutableStateOf<DownloadLinks?>(null) }
    LaunchedEffect(request, selectedAll) {
        result = collect(withContext(Dispatchers.Default) { request.targets(selectedAll) })
    }
    val links = result
    ConfirmDialog(
        title = stringResource(R.string.downloads_export_links_title),
        variant = ConfirmDialogVariant.WARNING,
        icon = Icons.Filled.Link,
        confirmText = stringResource(if (request.share) UiR.string.card_action_share else UiR.string.card_action_copy_link),
        confirmEnabled = !links?.urls.isNullOrEmpty(),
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
        bodyContent = {
            when {
                links == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                links.urls.isEmpty() -> Text(stringResource(R.string.downloads_export_links_empty))
                else -> Text(stringResource(R.string.downloads_export_links_summary, links.workCount, links.urls.size))
            }
            if (request.filter.active) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .toggleable(value = includeAll, role = Role.Checkbox, onValueChange = { includeAll = it })
                        .padding(vertical = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = includeAll, onCheckedChange = null)
                    Text(stringResource(R.string.downloads_export_links_all), Modifier.padding(start = Spacing.md))
                }
            }
        },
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
