package com.pixiv.reader.core.ui.component.input

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.pixiv.reader.core.network.update.AppUpdateVersion
import com.pixiv.reader.core.network.update.ReleaseNote
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.text.ChangelogMarkdownText
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing

@Composable
fun ReleaseHistoryList(
    entries: List<ReleaseNote>,
    modifier: Modifier = Modifier,
    fromVersion: String? = null,
    header: (@Composable () -> Unit)? = null,
) {
    val haptic = rememberHapticCue()
    key(fromVersion, entries.firstOrNull()?.tag) {
        LazyColumn(modifier = modifier.fillMaxWidth()) {
            if (header != null) item { header() }
            if (fromVersion != null && entries.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(
                            R.string.update_history_range,
                            fromVersion.trimStart('v', 'V'),
                            entries.first().tag.removePrefix("v"),
                            entries.size,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(vertical = Spacing.xs),
                    )
                    if (AppUpdateVersion.isPrereleaseTag(fromVersion) && entries.any { !it.isPrerelease }) {
                        StableReleaseNotice()
                    }
                }
            }
            itemsIndexed(entries, key = { _, entry -> entry.tag }) { index, entry ->
                val body = entry.notes
                var expanded by rememberSaveable {
                    mutableStateOf(index == 0 && (fromVersion == null || entries.size == 1))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Sizes.s48)
                        .clip(AppShapes.small)
                        .clickable(
                            enabled = body != null,
                            role = Role.Button,
                            onClickLabel = stringResource(
                                if (expanded) R.string.detail_collapse else R.string.detail_expand,
                            ),
                        ) {
                            haptic(PixivHaptics.HapticCue.TOGGLE)
                            expanded = !expanded
                        }
                        .padding(vertical = Spacing.xs),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (entry.isPrerelease) {
                                entry.tag + " · " + stringResource(R.string.update_prerelease_badge)
                            } else entry.tag,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!expanded || body == null) {
                            val preview = if (body == null) {
                                stringResource(R.string.update_history_missing)
                            } else remember(body) { releaseHeadline(body) }
                            if (preview.isNotEmpty()) {
                                Text(
                                    text = preview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (body != null) {
                        Icon(
                            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (expanded && body != null) {
                    ChangelogMarkdownText(body, Modifier.padding(bottom = Spacing.sm))
                }
            }
        }
    }
}

@Composable
internal fun StableReleaseNotice() {
    Text(
        text = stringResource(R.string.update_history_rollup),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = Spacing.sm),
    )
}

internal fun releaseHeadline(body: String): String = body.lineSequence()
    .firstOrNull { it.startsWith("- ") }
    ?.removePrefix("- ")
    ?.substringBefore('：')
    ?.replace("**", "")
    ?.replace("`", "")
    ?.trim()
    .orEmpty()
