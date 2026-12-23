package com.pixiv.reader.core.comment.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.comment.R
import com.pixiv.reader.core.comment.state.CommentSortOrder
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing

@Composable
fun CommentPaneHeader(
    sortOrder: CommentSortOrder,
    onToggle: () -> Unit,
    onBackToDetail: () -> Unit,
) {
    // 顶部返回条：切回详情
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onBackToDetail)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(Sizes.s20),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.core_comment_back_to_detail),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.weight(1f))
        // IconButton 自行消费点击，不会穿透到整行的返回点击
        CommentSortButton(
            sortOrder = sortOrder,
            onToggle = onToggle,
            tint = MaterialTheme.colorScheme.primary,
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun CommentSortButton(
    sortOrder: CommentSortOrder,
    onToggle: () -> Unit,
    tint: Color = Color.Unspecified,
) {
    val newest = sortOrder == CommentSortOrder.NEWEST_FIRST
    IconButton(onClick = onToggle) {
        Icon(
            imageVector = if (newest) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward,
            contentDescription = stringResource(
                if (newest) R.string.comment_sort_newest_first else R.string.comment_sort_oldest_first,
            ),
            tint = if (tint == Color.Unspecified) androidx.compose.material3.LocalContentColor.current else tint,
        )
    }
}
