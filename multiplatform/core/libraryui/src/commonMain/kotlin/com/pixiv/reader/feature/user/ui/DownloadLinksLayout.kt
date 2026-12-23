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

@Composable
fun DownloadLinksAction(
    expanded: Boolean,
    opening: Boolean,
    onExpanded: (Boolean) -> Unit,
    onOpen: (Boolean) -> Unit,
    shareLabel: String = stringResource(Res.string.downloads_export_links_share),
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
fun DownloadLinksDialog(
    links: DownloadLinks?,
    share: Boolean,
    active: Boolean,
    includeAll: Boolean,
    onChange: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    shareLabel: String = stringResource(Res.string.card_action_share),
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
