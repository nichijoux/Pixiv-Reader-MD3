package com.pixiv.reader.feature.bookmark

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.input.CompactFilterChip
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.PillSelectButton
import com.pixiv.reader.core.ui.component.input.PillSelectMenuItem
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun BookmarkTopBar(
    onBack: () -> Unit,
    hasVisible: Boolean,
    selectionMode: Boolean,
    onToggle: () -> Unit,
) {
    BackTopAppBar(
        title = stringResource(Res.string.bookmark_title),
        onBack = onBack,
        actions = {
            if (hasVisible) {
                IconButton(
                    onClick = onToggle,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Checklist,
                        contentDescription = stringResource(Res.string.bookmark_select_mode_cd),
                        tint = if (selectionMode) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        },
    )
}

/**
 * 收藏页双层导航筛选头：
 * 一级为「插画 / 小说」胶囊分段（驱动 Pager 滑动切换），
 * 二级为紧凑筛选条，将「公开 / 私密」轻量化筛选芯片与「标签」下拉胶囊收敛在同一行。
 */
@Composable
fun BookmarkFilterHeader(
    pager: PagerState,
    onSelectPage: (Int) -> Unit,
    restrict: BookmarkRestrict,
    onSelectRestrict: (BookmarkRestrict) -> Unit,
    tags: List<String?>,
    selectedTag: String?,
    onSelectTag: (String?) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        PillSegmentedRow(
            options = BookmarkType.entries.mapIndexed { index, tab -> index to tab.labelRes },
            selected = pager.currentPage,
            pagerState = pager,
            onSelect = onSelectPage,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.xxs,
                    bottom = Spacing.xs,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            CompactFilterChip(
                label = stringResource(BookmarkRestrict.PUBLIC.labelRes),
                icon = Icons.Outlined.Public,
                selected = restrict == BookmarkRestrict.PUBLIC,
                accent = SettingAccentBlue,
                onClick = { onSelectRestrict(BookmarkRestrict.PUBLIC) },
            )
            CompactFilterChip(
                label = stringResource(BookmarkRestrict.PRIVATE.labelRes),
                icon = Icons.Outlined.Lock,
                selected = restrict == BookmarkRestrict.PRIVATE,
                accent = SettingAccentViolet,
                onClick = { onSelectRestrict(BookmarkRestrict.PRIVATE) },
            )
            Spacer(Modifier.weight(1f))
            if (tags.isNotEmpty()) {
                var tagMenuExpanded by remember { mutableStateOf(false) }
                PillSelectButton(
                    label = selectedTag ?: stringResource(Res.string.bookmark_tag_all),
                    leadingIcon = Icons.Filled.Tag,
                    expanded = tagMenuExpanded,
                    onExpandedChange = { tagMenuExpanded = it },
                    active = selectedTag != null,
                    accent = SettingAccentPink,
                    maxLabelWidth = 120.dp,
                ) { dismiss ->
                    PillSelectMenuItem(
                        text = stringResource(Res.string.bookmark_tag_all),
                        selected = selectedTag == null,
                        accent = SettingAccentPink,
                        onClick = {
                            onSelectTag(null)
                            dismiss()
                        },
                    )
                    tags.forEach { tag ->
                        val tagName = tag.orEmpty()
                        if (tagName.isNotBlank()) {
                            PillSelectMenuItem(
                                text = tagName,
                                selected = selectedTag == tagName,
                                accent = SettingAccentPink,
                                onClick = {
                                    onSelectTag(tagName)
                                    dismiss()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
