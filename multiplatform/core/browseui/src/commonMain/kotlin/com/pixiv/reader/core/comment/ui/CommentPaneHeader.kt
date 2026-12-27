package com.pixiv.reader.core.comment.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.pixiv.reader.core.comment.state.CommentSortOrder
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

/** 全屏页显示计数，内嵌页优先返回当前作品。翻页和输入条由列表内容统一管理。 */
@Composable
fun CommentPage(
    sortOrder: CommentSortOrder,
    onToggle: () -> Unit,
    onBack: () -> Unit,
    count: Int? = null,
    content: @Composable (Modifier) -> Unit,
) {
    if (count == null) {
        Column(Modifier.fillMaxSize()) {
            CommentPaneHeader(sortOrder, onToggle, onBack)
            content(Modifier.weight(1f))
        }
    } else {
        Scaffold(
            topBar = {
                BackTopAppBar(
                    title = stringResource(Res.string.core_comment_title, count),
                    onBack = onBack,
                    actions = { CommentSortButton(sortOrder, onToggle) },
                )
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { padding -> content(Modifier.fillMaxSize().padding(padding)) }
    }
}

@Composable
private fun CommentPaneHeader(
    sortOrder: CommentSortOrder,
    onToggle: () -> Unit,
    onBackToDetail: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Spacing.xs, end = Spacing.md, top = Spacing.sm, bottom = Spacing.sm),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .clip(AppShapes.pill)
                .clickable(onClick = onBackToDetail)
                .padding(horizontal = Spacing.sm, vertical = Spacing.smPlus),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Sizes.s20),
            )
            Spacer(Modifier.width(Spacing.xsPlus))
            Text(
                text = stringResource(Res.string.core_comment_back_to_detail),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        CommentSortButton(
            sortOrder = sortOrder,
            onToggle = onToggle,
            tint = MaterialTheme.colorScheme.primary,
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun CommentSortButton(
    sortOrder: CommentSortOrder,
    onToggle: () -> Unit,
    tint: Color = Color.Unspecified,
) {
    val newest = sortOrder == CommentSortOrder.NEWEST_FIRST
    IconButton(onClick = onToggle) {
        Icon(
            imageVector = if (newest) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward,
            contentDescription = stringResource(
                if (newest) Res.string.comment_sort_newest_first else Res.string.comment_sort_oldest_first,
            ),
            tint = if (tint == Color.Unspecified) androidx.compose.material3.LocalContentColor.current else tint,
        )
    }
}
