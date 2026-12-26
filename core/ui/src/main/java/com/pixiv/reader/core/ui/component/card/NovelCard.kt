package com.pixiv.reader.core.ui.component.card

import com.pixiv.reader.shared.cardWork
import androidx.compose.runtime.remember
import com.pixiv.reader.core.ui.component.actions.androidCardControls
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.common.model.NovelCardData

@Composable
fun NovelCard(
    novel: NovelCardData,
    onClick: () -> Unit,
    onOpenAuthor: () -> Unit,
    onToggleFavorite: ((Boolean) -> Unit)?,
    onTagClick: (String) -> Unit,
    onSeriesClick: (Long) -> Unit = {},
    rank: Int? = null,
    showFavoriteCount: Boolean = true,
    coverBadge: (@Composable () -> Unit)? = null,
    coverWidth: Dp = 104.dp,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    onBookmarkUnknown: (() -> Unit)? = null,
    localOnly: Boolean = false,
) {
    val controls = androidCardControls(
        remember(novel) { novel.cardWork() },
        localOnly = localOnly, payload = { novel.copy(isFavorite = false) },
        onClick = onClick, onToggle = onToggleFavorite, onUnknown = onBookmarkUnknown,
    )
    NovelCardContent(
        novel, controls, onOpenAuthor, onTagClick, onSeriesClick, { formatCountForNovel(it) },
        modifier, rank, showFavoriteCount, coverBadge, coverWidth, selectionMode, selected, onToggleSelect,
    )
}
