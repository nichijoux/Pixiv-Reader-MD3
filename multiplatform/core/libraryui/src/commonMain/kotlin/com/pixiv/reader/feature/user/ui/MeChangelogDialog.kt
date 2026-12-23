package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.update.ReleaseArchive
import com.pixiv.reader.core.network.update.ReleaseNote
import com.pixiv.reader.core.network.update.releaseNotesBetween
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.ReleaseHistoryList
import com.pixiv.reader.core.ui.component.text.ChangelogMarkdownText
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeChangelogDialog(changelog: ReleaseArchive?, onDismiss: () -> Unit) {
    var fromTag by rememberSaveable { mutableStateOf<String?>(null) }
    var targetTag by rememberSaveable { mutableStateOf<String?>(null) }
    ConfirmDialog(
        title = stringResource(Res.string.me_changelog),
        confirmText = stringResource(Res.string.common_ok),
        icon = Icons.Filled.NewReleases,
        accent = SettingAccentGreen,
        variant = ConfirmDialogVariant.WARNING,
        showDismissButton = false,
        reserveActionSpace = true,
        modifier = Modifier.widthIn(max = 600.dp),
        onConfirm = onDismiss,
        onDismiss = onDismiss,
    ) {
        val body = Modifier.heightIn(max = 460.dp)
        when {
            changelog == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            changelog.entries.isEmpty() -> if (changelog.fallback.isNotBlank()) {
                ChangelogMarkdownText(changelog.fallback, body.verticalScroll(rememberScrollState()))
            } else {
                Text(
                    text = stringResource(Res.string.me_changelog_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> {
                val all = changelog.entries
                val targetIndex = all.indexOfFirst { it.tag == targetTag }.coerceAtLeast(0)
                val fromIndex = all.indexOfFirst { it.tag == fromTag }
                val from = all.getOrNull(fromIndex)?.tag?.takeIf { fromIndex > targetIndex }
                val target = all[targetIndex].tag
                val entries = remember(all, from, target) {
                    if (from == null) all else releaseNotesBetween(all, from, target)
                }
                ReleaseHistoryList(entries = entries, modifier = body, fromVersion = from) {
                    if (all.size > 1) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            VersionPicker(
                                label = if (from == null) stringResource(Res.string.me_changelog_choose)
                                else stringResource(Res.string.me_changelog_from, from),
                                versions = all.drop(targetIndex + 1),
                            ) { fromTag = it }
                            if (from != null) {
                                VersionPicker(
                                    label = stringResource(Res.string.me_changelog_to, target),
                                    versions = all.take(fromIndex),
                                ) { targetTag = it }
                                TextButton(onClick = { fromTag = null; targetTag = null }) {
                                    Text(stringResource(Res.string.me_changelog_all))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VersionPicker(label: String, versions: List<ReleaseNote>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FilledTonalButton(onClick = { expanded = true }) {
            Text(label)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = AppShapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.heightIn(max = 320.dp),
        ) {
            versions.forEach { note ->
                DropdownMenuItem(
                    text = { Text(note.tag) },
                    onClick = {
                        expanded = false
                        onSelect(note.tag)
                    },
                )
            }
        }
    }
}
