package com.pixiv.reader.feature.discover.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.pixiv.reader.shared.SearchGenreOption
import com.pixiv.reader.shared.SearchLangOption
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.discover.state.AiFilter
import com.pixiv.reader.feature.discover.state.R18Filter
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.feature.discover.state.projectedSearchSort
import com.pixiv.reader.feature.discover.state.projectedSearchTarget
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun ActiveFilterChips(
    filters: List<Pair<String, (SearchFilters) -> SearchFilters>>,
    onRemove: ((SearchFilters) -> SearchFilters) -> Unit,
    onClear: () -> Unit,
) {
    if (filters.isEmpty()) return
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = Spacing.xs),
        contentPadding = PaddingValues(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(filters.size) { index ->
            val (label, remove) = filters[index]
            InputChip(
                selected = true,
                onClick = { onRemove(remove) },
                label = { Text(label) },
                trailingIcon = {
                    Icon(Icons.Filled.Close, stringResource(Res.string.search_remove_filter, label))
                },
            )
        }
        item(key = "clear_filters") {
            TextButton(onClick = onClear) {
                Text(stringResource(Res.string.search_clear_filters))
            }
        }
    }
}

@Composable
fun activeSearchFilters(
    type: SearchType,
    f: SearchFilters,
    genres: List<SearchGenreOption>,
    languages: List<SearchLangOption>,
): List<Pair<String, (SearchFilters) -> SearchFilters>> {
    if (type == SearchType.USER) return emptyList()
    val defaults = SearchFilters()
    val effectiveSort = projectedSearchSort(type, f.sort)
    val effectiveTarget = projectedSearchTarget(type, f.searchTarget)
    return buildList {
        if (effectiveSort != defaults.sort) add(sortSummary(effectiveSort) to { it.copy(sort = defaults.sort) })
        if (effectiveTarget != defaults.searchTarget) {
            add(targetSummary(effectiveTarget) to { it.copy(searchTarget = defaults.searchTarget) })
        }
        if (f.bookmarkNumMin != null) add(bookmarkSummary(f.bookmarkNumMin) to { it.copy(bookmarkNumMin = null) })
        if (f.keywordUsersBucket != null) {
            add(keywordBookmarkSummary(f.keywordUsersBucket) to { it.copy(keywordUsersBucket = null) })
        }
        if (f.durationBucket != null || f.startDate != null || f.endDate != null) {
            add(durationSummary(f) to { it.copy(durationBucket = null, startDate = null, endDate = null) })
        }
        if (f.aiType != AiFilter.ALL) {
            val label = if (f.aiType == AiFilter.AI_ONLY) Res.string.filter_ai_only else Res.string.filter_ai_human
            add(stringResource(label) to { it.copy(aiType = AiFilter.ALL) })
        }
        if (f.r18Mode != R18Filter.ALL) {
            val label = if (f.r18Mode == R18Filter.R18_ONLY) Res.string.filter_r18_only else Res.string.filter_r18_safe
            add(stringResource(label) to { it.copy(r18Mode = R18Filter.ALL) })
        }
        if (f.lang != null) add(langSummary(f.lang, languages) to { it.copy(lang = null) })
        when (type) {
            SearchType.ILLUST -> {
                f.tool?.let { tool -> add(tool to { it.copy(tool = null) }) }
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
                    add(stringResource(Res.string.filter_original_only) to { it.copy(isOriginalOnly = null) })
                }
                if (f.isReplaceableOnly == true) {
                    add(stringResource(Res.string.filter_replaceable_only) to { it.copy(isReplaceableOnly = null) })
                }
            }
            SearchType.USER -> Unit
        }
    }
}
