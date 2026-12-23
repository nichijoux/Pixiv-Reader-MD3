package com.pixiv.reader.feature.discover.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.feature.discover.state.DiscoverViewModel

@Composable
internal fun ActiveFilterChipsRow(viewModel: DiscoverViewModel) {
    val search by viewModel.submittedSearch.collectAsStateWithLifecycle()
    if (search == null) return
    val current = search ?: return
    val genres by viewModel.genreOptions.collectAsStateWithLifecycle()
    val languages by viewModel.langOptions.collectAsStateWithLifecycle()
    val filters = activeSearchFilters(current.type, current.filters, genres, languages)
    ActiveFilterChips(filters, viewModel::updateFiltersAndRefresh, viewModel::clearFiltersAndRetry)
}
