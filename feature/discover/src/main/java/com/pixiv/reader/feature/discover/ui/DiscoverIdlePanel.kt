package com.pixiv.reader.feature.discover.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.pixiv.reader.shared.design.localizedString as stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.database.entity.SearchHistoryEntity
import com.pixiv.reader.feature.discover.state.DiscoverViewModel
import com.pixiv.reader.feature.discover.state.labelRes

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
    val genres by viewModel.genreOptions.collectAsStateWithLifecycle()
    val languages by viewModel.langOptions.collectAsStateWithLifecycle()

    DiscoverIdleLayout(
        hotTags = hotTags.map { it.tag to (it.translated_name ?: it.tag.orEmpty()) },
        history = history,
        historyTerm = { it.keyword },
        onRemoveHistory = viewModel::removeHistory,
        onClearHistory = viewModel::clearHistory,
        onSearch = { viewModel.onQueryChange(it); viewModel.search() },
        savedSearches = savedSearches,
        savedTerm = { it.keyword },
        savedLabels = { search ->
            listOf(stringResource(search.type.labelRes)) +
                activeSearchFilters(search.type, search.filters, genres, languages).map { it.first }
        },
        onOpenSaved = viewModel::openSavedSearch,
        onRemoveSaved = { viewModel.setSearchSaved(it, false) },
        onOpenPixivision = onOpenPixivision,
        onOpenUserRanking = onOpenUserRanking,
        onOpenAiRanking = onOpenAiRanking,
        onOpenEraRanking = onOpenEraRanking,
        onOpenWallpaperRanking = onOpenWallpaperRanking,
        onOpenReverseSearch = onOpenReverseSearch,
    )
}
