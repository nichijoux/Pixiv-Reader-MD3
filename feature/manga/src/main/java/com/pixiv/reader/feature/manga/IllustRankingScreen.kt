package com.pixiv.reader.feature.manga

import androidx.compose.runtime.Composable
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane

import com.pixiv.reader.core.ranking.ui.ArtworkRankingScreen
import com.pixiv.reader.core.ranking.state.ArtworkRankingViewModel

@Composable
internal fun IllustRankingScreen(
    title: String,
    emptyText: String,
    placeholderText: String,
    viewModel: ArtworkRankingViewModel,
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onSearchTag: (String) -> Unit = {},
) {
    ArtworkRankingScreen(
        title, emptyText, viewModel, onBack, onOpenIllust, onOpenUser, onSearchTag,
        detailPane = { selectedId ->
            IllustDetailWithCommentsPane(
                selectedId = selectedId,
                placeholder = placeholderText,
                onOpenUser = onOpenUser,
                onOpenViewer = onOpenViewer,
                onSearchTag = onSearchTag,
            )
        },
    )
}
