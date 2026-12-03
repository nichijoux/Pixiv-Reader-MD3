package com.pixiv.reader.feature.user.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.api.model.Profile
import com.pixiv.api.model.User
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.download.BatchDownloadSpec
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics.HapticCue
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.R

private val NOVEL_FORMATS = listOf(
    DownloadEntryEntity.FORMAT_EPUB to R.string.downloads_format_epub,
    DownloadEntryEntity.FORMAT_TXT to R.string.downloads_format_txt,
    DownloadEntryEntity.FORMAT_MARKDOWN to R.string.downloads_format_markdown,
    DownloadEntryEntity.FORMAT_PDF to R.string.downloads_format_pdf,
    DownloadEntryEntity.FORMAT_DOCX to R.string.downloads_format_docx,
)

private val LIMIT_OPTIONS = listOf(
    20 to R.string.batch_limit_20,
    50 to R.string.batch_limit_50,
    100 to R.string.batch_limit_100,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun UserBatchDownloadSheet(
    user: User,
    profile: Profile?,
    activeBatch: BatchDownloadEntity?,
    onStart: (BatchDownloadSpec) -> Unit,
    onOpenDownloads: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = rememberHapticCue()

    val hasIllust = profile == null || profile.total_illusts > 0
    val hasManga = profile == null || profile.total_manga > 0
    val hasNovel = profile == null || profile.total_novels == null || profile.total_novels!! > 0

    var includeIllust by rememberSaveable(user.id) { mutableStateOf(hasIllust) }
    var includeManga by rememberSaveable(user.id) { mutableStateOf(hasManga) }
    var includeNovel by rememberSaveable(user.id) { mutableStateOf(hasNovel) }
    var novelFormat by rememberSaveable(user.id) { mutableStateOf(DownloadEntryEntity.FORMAT_EPUB) }
    var maxPerCategory by rememberSaveable(user.id) { mutableIntStateOf(BatchDownloadSpec.DEFAULT_MAX_PER_CATEGORY) }
    val defaultExcludeR18 = LocalContentFilter.current.hideR18
    var skipExisting by rememberSaveable(user.id) { mutableStateOf(true) }
    var excludeR18 by rememberSaveable(user.id) { mutableStateOf(defaultExcludeR18) }
    var unmeteredOnly by rememberSaveable(user.id) { mutableStateOf(true) }

    val anySelected = includeIllust || includeManga || includeNovel

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            // ── 顶部作者摘要 ───────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lgPlus, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UserAvatar(
                    name = user.name.orEmpty(),
                    avatarUrl = user.profile_image_urls?.best(),
                    modifier = Modifier.size(44.dp),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = Spacing.md),
                ) {
                    Text(
                        text = stringResource(R.string.batch_sheet_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = buildAuthorSummary(user.name.orEmpty(), profile),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // ── 可滚动配置主体（小屏与大字号下底部操作栏始终可达）────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.lgPlus, vertical = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                SectionTitle(
                    text = stringResource(R.string.batch_section_content),
                    icon = Icons.Filled.Download,
                    accent = SettingAccentBlue,
                )
                BatchCategoryRow(
                    icon = Icons.Filled.Image,
                    accent = SettingAccentBlue,
                    title = stringResource(R.string.batch_category_illust),
                    subtitle = stringResource(R.string.batch_category_illust_desc),
                    count = profile?.total_illusts,
                    checked = includeIllust,
                    onCheckedChange = { includeIllust = it },
                )
                BatchCategoryRow(
                    icon = Icons.Filled.Collections,
                    accent = SettingAccentTeal,
                    title = stringResource(R.string.batch_category_manga),
                    subtitle = stringResource(R.string.batch_category_manga_desc),
                    count = profile?.total_manga,
                    checked = includeManga,
                    onCheckedChange = { includeManga = it },
                )
                BatchCategoryRow(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    accent = SettingAccentViolet,
                    title = stringResource(R.string.batch_category_novel),
                    subtitle = stringResource(R.string.batch_category_novel_desc),
                    count = profile?.total_novels,
                    checked = includeNovel,
                    onCheckedChange = { includeNovel = it },
                )

                AnimatedVisibility(visible = includeNovel) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = Spacing.md, top = Spacing.xs, bottom = Spacing.xs),
                    ) {
                        Text(
                            text = stringResource(R.string.batch_novel_format_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = Spacing.xs),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            NOVEL_FORMATS.forEach { (fmt, labelRes) ->
                                FilterChip(
                                    selected = novelFormat == fmt,
                                    onClick = {
                                        haptic(HapticCue.SELECT)
                                        novelFormat = fmt
                                    },
                                    label = { Text(stringResource(labelRes)) },
                                )
                            }
                        }
                    }
                }

                SectionTitle(
                    text = stringResource(R.string.batch_section_scope),
                    icon = Icons.Filled.FilterList,
                    accent = SettingAccentAmber,
                    modifier = Modifier.padding(top = Spacing.sm),
                )
                Text(
                    text = stringResource(R.string.batch_limit_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PillSegmentedRow(
                    options = LIMIT_OPTIONS,
                    selected = maxPerCategory,
                    onSelect = { maxPerCategory = it },
                    modifier = Modifier.fillMaxWidth(),
                )

                SectionTitle(
                    text = stringResource(R.string.batch_section_options),
                    icon = Icons.Filled.Tune,
                    accent = SettingAccentTeal,
                    modifier = Modifier.padding(top = Spacing.sm),
                )
                BatchSwitchRow(
                    title = stringResource(R.string.batch_option_skip_existing),
                    subtitle = stringResource(R.string.batch_option_skip_existing_desc),
                    checked = skipExisting,
                    onCheckedChange = {
                        haptic(HapticCue.TOGGLE)
                        skipExisting = it
                    },
                )
                BatchSwitchRow(
                    title = stringResource(R.string.batch_option_exclude_r18),
                    subtitle = stringResource(R.string.batch_option_exclude_r18_desc),
                    checked = excludeR18,
                    onCheckedChange = {
                        haptic(HapticCue.TOGGLE)
                        excludeR18 = it
                    },
                )
                BatchSwitchRow(
                    title = stringResource(R.string.batch_option_unmetered_only),
                    subtitle = stringResource(R.string.batch_option_unmetered_only_desc),
                    checked = unmeteredOnly,
                    onCheckedChange = {
                        haptic(HapticCue.TOGGLE)
                        unmeteredOnly = it
                    },
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // ── 固定底部操作栏 ─────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lgPlus, vertical = Spacing.md),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.me_cancel))
                }
                Spacer(Modifier.width(Spacing.sm))
                if (activeBatch != null) {
                    Button(
                        onClick = {
                            onDismiss()
                            onOpenDownloads()
                        },
                    ) {
                        Text(stringResource(R.string.batch_action_view_active))
                    }
                } else {
                    Button(
                        enabled = anySelected,
                        onClick = {
                            haptic(HapticCue.SUCCESS)
                            onStart(
                                BatchDownloadSpec(
                                    targetUserId = user.id,
                                    targetUserName = user.name.orEmpty().ifBlank { user.id.toString() },
                                    targetUserAvatarUrl = user.profile_image_urls?.best(),
                                    includeIllust = includeIllust,
                                    includeManga = includeManga,
                                    includeNovel = includeNovel,
                                    novelFormat = novelFormat,
                                    maxPerCategory = maxPerCategory,
                                    skipExisting = skipExisting,
                                    excludeR18 = excludeR18,
                                    unmeteredOnly = unmeteredOnly,
                                ),
                            )
                        },
                    ) {
                        Text(stringResource(R.string.batch_action_start))
                    }
                }
            }
        }
    }
}

@Composable
private fun buildAuthorSummary(name: String, profile: Profile?): String {
    if (profile == null) return name
    val parts = buildList {
        if (name.isNotBlank()) add(name)
        add(stringResource(R.string.batch_stat_illust, profile.total_illusts))
        if (profile.total_manga > 0) {
            add(stringResource(R.string.batch_stat_manga, profile.total_manga))
        }
        profile.total_novels?.let { count ->
            add(stringResource(R.string.batch_stat_novel, count))
        }
    }
    return parts.joinToString(" · ")
}

@Composable
private fun BatchCategoryRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    count: Int?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.card)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = Spacing.xsPlus, horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccentIconBadge(icon = icon, accent = accent, size = 36.dp, cornerRadius = 10.dp, iconSize = 18.dp)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = Spacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                if (count != null) {
                    Text(
                        text = " ($count)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun BatchSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.card)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = Spacing.xsPlus, horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = Spacing.md),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
