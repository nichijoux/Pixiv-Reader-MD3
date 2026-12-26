package com.pixiv.reader.feature.discover.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.database.entity.SearchHistoryEntity
import com.pixiv.reader.feature.discover.state.DiscoverViewModel

@Composable
internal fun IdlePanel(
    hotTags: List<TrendingTag>,
    history: List<SearchHistoryEntity>,
    viewModel: DiscoverViewModel,
    onOpenPixivision: () -> Unit = {},
    onOpenUserRanking: () -> Unit = {},
    onOpenAiRanking: () -> Unit = {},
    onOpenEraRanking: () -> Unit = {},
    onOpenWallpaperRanking: () -> Unit = {},
    onOpenReverseSearch: () -> Unit = {},
) {
    val savedSearches by viewModel.savedSearches.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()

    DiscoverIdleLayout(
        hotTags = hotTags.map { it.tag to (it.translated_name ?: it.tag.orEmpty()) },
        history = history,
        historyTerm = { it.keyword },
        onRemoveHistory = viewModel::removeHistory,
        onClearHistory = viewModel::clearHistory,
        onSearch = { viewModel.session.submit(it) },
        savedSearches = savedSearches,
        savedTerm = { it.keyword },
        savedLabels = { it.labels(options) },
        onOpenSaved = { viewModel.session.submit(it.keyword, it.type, it.filters) },
        onRemoveSaved = { viewModel.setSearchSaved(it, false) },
        onOpenPixivision = onOpenPixivision,
        onOpenUserRanking = onOpenUserRanking,
        onOpenAiRanking = onOpenAiRanking,
        onOpenEraRanking = onOpenEraRanking,
        onOpenWallpaperRanking = onOpenWallpaperRanking,
        onOpenReverseSearch = onOpenReverseSearch,
    )
}
