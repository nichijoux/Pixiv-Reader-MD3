package com.pixiv.reader.feature.discover.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.SearchGenreOption
import com.pixiv.api.model.SearchLangOption
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.discover.R
import com.pixiv.reader.feature.discover.state.AiFilter
import com.pixiv.reader.feature.discover.state.DiscoverViewModel
import com.pixiv.reader.feature.discover.state.R18Filter
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchType

@Composable
internal fun SearchActionRow(
    viewModel: DiscoverViewModel,
    showSelectToggle: Boolean = false,
    selectionMode: Boolean = false,
    onToggleSelectionMode: () -> Unit = {},
) {
    val submitted by viewModel.submittedSearch.collectAsStateWithLifecycle()
    val search = submitted
    if (search == null && !showSelectToggle) return
    val savedSearches by viewModel.savedSearches.collectAsStateWithLifecycle()
    val genres by viewModel.genreOptions.collectAsStateWithLifecycle()
    val languages by viewModel.langOptions.collectAsStateWithLifecycle()
    val filters = search?.let { activeSearchFilters(it.type, it.filters, genres, languages) }.orEmpty()
    val saved = search != null && search in savedSearches
    val update: (SearchFilters) -> Unit = { updated ->
        viewModel.applyFilters(updated)
        viewModel.search()
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (search != null) {
                items(filters.size) { index ->
                    val (label, remove) = filters[index]
                    InputChip(
                        selected = true,
                        onClick = { update(remove(search.filters)) },
                        label = { Text(label) },
                        trailingIcon = {
                            Icon(Icons.Filled.Close, stringResource(R.string.search_remove_filter, label))
                        },
                    )
                }
                if (filters.isNotEmpty()) {
                    item {
                        TextButton(onClick = { update(SearchFilters()) }) {
                            Text(stringResource(R.string.search_clear_filters))
                        }
                    }
                }
            }
        }
        if (showSelectToggle) {
            IconButton(onClick = onToggleSelectionMode) {
                Icon(
                    imageVector = Icons.Filled.Checklist,
                    contentDescription = stringResource(CoreUiR.string.select_mode_cd),
                    tint = if (selectionMode) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        if (search != null) {
            IconToggleButton(checked = saved, onCheckedChange = { viewModel.setSearchSaved(search, it) }) {
                Icon(
                    if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    stringResource(if (saved) R.string.search_remove_saved else R.string.search_save),
                )
            }
        }
    }
}

@Composable
internal fun activeSearchFilters(
    type: SearchType,
    f: SearchFilters,
    genres: List<SearchGenreOption>,
    languages: List<SearchLangOption>,
): List<Pair<String, (SearchFilters) -> SearchFilters>> {
    if (type == SearchType.USER) return emptyList()
    val defaults = SearchFilters()
    return buildList {
        if (f.sort != defaults.sort) add(sortSummary(f.sort) to { it.copy(sort = defaults.sort) })
        if (f.searchTarget != defaults.searchTarget) {
            add(targetSummary(f.searchTarget) to { it.copy(searchTarget = defaults.searchTarget) })
        }
        if (f.bookmarkNumMin != null) add(bookmarkSummary(f.bookmarkNumMin) to { it.copy(bookmarkNumMin = null) })
        if (f.keywordUsersBucket != null) {
            add(keywordBookmarkSummary(f.keywordUsersBucket) to { it.copy(keywordUsersBucket = null) })
        }
        if (f.durationBucket != null || f.startDate != null || f.endDate != null) {
            add(durationSummary(f) to { it.copy(durationBucket = null, startDate = null, endDate = null) })
        }
        if (f.aiType != AiFilter.ALL) {
            val label = if (f.aiType == AiFilter.AI_ONLY) R.string.filter_ai_only else R.string.filter_ai_human
            add(stringResource(label) to { it.copy(aiType = AiFilter.ALL) })
        }
        if (f.r18Mode != R18Filter.ALL) {
            val label = if (f.r18Mode == R18Filter.R18_ONLY) R.string.filter_r18_only else R.string.filter_r18_safe
            add(stringResource(label) to { it.copy(r18Mode = R18Filter.ALL) })
        }
        if (f.lang != null) add(langSummary(f.lang, languages) to { it.copy(lang = null) })
        when (type) {
            SearchType.ILLUST -> {
                if (f.tool != null) add(f.tool to { it.copy(tool = null) })
                if (f.ratioPattern != null) add(ratioSummary(f.ratioPattern) to { it.copy(ratioPattern = null) })
                if (f.resolutionBucket != null) {
                    add(resolutionSummary(f.resolutionBucket) to { it.copy(resolutionBucket = null) })
                }
                if (f.contentType != null && f.contentType != "illust_and_manga_and_ugoira") {
                    add(contentTypeSummary(f.contentType) to { it.copy(contentType = null) })
                }
            }
            SearchType.NOVEL -> {
                if (f.genre != null) add(genreSummary(f.genre, genres) to { it.copy(genre = null) })
                if (f.bodyLengthUnit != null && (f.bodyLengthMin != null || f.bodyLengthMax != null)) {
                    add(bodyLengthSummary(f) to { it.copy(bodyLengthUnit = null, bodyLengthMin = null, bodyLengthMax = null) })
                }
                if (f.isOriginalOnly == true) {
                    add(stringResource(R.string.filter_original_only) to { it.copy(isOriginalOnly = null) })
                }
                if (f.isReplaceableOnly == true) {
                    add(stringResource(R.string.filter_replaceable_only) to { it.copy(isReplaceableOnly = null) })
                }
            }
            SearchType.USER -> Unit
        }
    }
}
