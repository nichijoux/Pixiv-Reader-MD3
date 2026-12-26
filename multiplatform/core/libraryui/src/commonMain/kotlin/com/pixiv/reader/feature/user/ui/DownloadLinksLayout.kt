package com.pixiv.reader.feature.user.ui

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
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.pixiv.reader.core.data.DownloadLinks
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

class LinkSelection<T>(
    val share: Boolean,
    entries: List<T>,
    val filter: DownloadListFilter,
    val current: () -> Boolean,
    select: DownloadListFilter.(List<T>) -> List<T>,
    freeze: ((T) -> T)? = null,
) {
    private val all = if (freeze == null) entries.toList() else entries.map(freeze)
    private val filtered = filter.select(all)

    fun targets(includeAll: Boolean = false) = if (includeAll) all else filtered
}

// 快照必须在发起操作时绑定连接，后台读取结束后再确认，范围切换只使用冻结的列表。
suspend fun <T> prepareDownloadLinks(
    current: () -> Boolean,
    snapshot: suspend (() -> Boolean) -> LinkSelection<T>,
): LinkSelection<T> = withContext(Dispatchers.Default) {
    check(current())
    snapshot(current).also { check(current()) }
}

@Composable
fun <T> DownloadLinksMenu(
    visible: Boolean,
    prepare: suspend (Boolean) -> LinkSelection<T>,
    collect: suspend (List<T>, () -> Boolean) -> DownloadLinks,
    send: (DownloadLinks, Boolean) -> Unit,
    onFailure: () -> Unit,
    shareLabel: String = stringResource(Res.string.downloads_export_links_share),
    confirmLabel: String = stringResource(Res.string.card_action_share),
) {
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<LinkSelection<T>?>(null) }
    if (visible) {
        DownloadLinksAction(expanded, opening, { expanded = it }, { share ->
            expanded = false
            if (!opening && pending == null) {
                opening = true
                scope.launch {
                    try {
                        val selection = prepare(share)
                        if (selection.current()) pending = selection else onFailure()
                    } catch (_: Exception) {
                        currentCoroutineContext().ensureActive()
                        onFailure()
                    } finally {
                        opening = false
                    }
                }
            }
        }, shareLabel)
    }
    val request = pending ?: return
    var includeAll by remember(request) { mutableStateOf(false) }
    val selectedAll = includeAll
    var links by remember(request, selectedAll) { mutableStateOf<DownloadLinks?>(null) }
    LaunchedEffect(request, selectedAll) {
        try {
            val result = collect(request.targets(selectedAll), request.current)
            currentCoroutineContext().ensureActive()
            links = result
        } catch (_: Exception) {
            // 范围切换和关闭弹窗会取消旧收集，只有当前请求才需要提示失败。
            currentCoroutineContext().ensureActive()
            if (pending === request && selectedAll == includeAll) {
                pending = null
                onFailure()
            }
        }
    }
    DownloadLinksDialog(
        links = links,
        share = request.share,
        active = request.filter.active,
        includeAll = selectedAll,
        onChange = { includeAll = it },
        onConfirm = {
            val result = links
            if (pending === request && selectedAll == includeAll && result != null && result.urls.isNotEmpty()) {
                pending = null
                if (request.current()) send(result, request.share) else onFailure()
            }
        },
        onDismiss = { pending = null },
        shareLabel = confirmLabel,
    )
}

@Composable
private fun DownloadLinksAction(
    expanded: Boolean,
    opening: Boolean,
    onExpanded: (Boolean) -> Unit,
    onOpen: (Boolean) -> Unit,
    shareLabel: String,
) {
    Box {
        IconButton(onClick = { onExpanded(true) }, enabled = !opening) {
            Icon(Icons.Filled.Link, contentDescription = stringResource(Res.string.downloads_export_links_title))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpanded(false) },
            shape = AppShapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.downloads_export_links_copy)) },
                leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                onClick = { onOpen(false) },
            )
            DropdownMenuItem(
                text = { Text(shareLabel) },
                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                onClick = { onOpen(true) },
            )
        }
    }

}

@Composable
private fun DownloadLinksDialog(
    links: DownloadLinks?,
    share: Boolean,
    active: Boolean,
    includeAll: Boolean,
    onChange: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    shareLabel: String,
) {
    ConfirmDialog(
        title = stringResource(Res.string.downloads_export_links_title),
        variant = ConfirmDialogVariant.WARNING,
        icon = Icons.Filled.Link,
        confirmText = if (share) shareLabel else stringResource(Res.string.card_action_copy_link),
        confirmEnabled = !links?.urls.isNullOrEmpty(),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        bodyContent = {
            when {
                links == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                links.urls.isEmpty() -> Text(stringResource(Res.string.downloads_export_links_empty))
                else -> Text(stringResource(Res.string.downloads_export_links_summary, links.workCount, links.urls.size))
            }
            if (active) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .toggleable(value = includeAll, role = Role.Checkbox, onValueChange = onChange)
                        .padding(vertical = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = includeAll, onCheckedChange = null)
                    Text(stringResource(Res.string.downloads_export_links_all), Modifier.padding(start = Spacing.md))
                }
            }
        },
    )
}
