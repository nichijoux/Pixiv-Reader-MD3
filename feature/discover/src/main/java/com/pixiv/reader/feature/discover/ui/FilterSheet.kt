package com.pixiv.reader.feature.discover.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pixiv.api.model.SearchGenreOption
import com.pixiv.api.model.SearchLangOption
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.feature.discover.R
import com.pixiv.reader.feature.discover.state.AiFilter
import com.pixiv.reader.feature.discover.state.R18Filter
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.projectedSearchSort
import com.pixiv.reader.feature.discover.state.projectedSearchTarget
import com.pixiv.reader.feature.discover.state.withSort
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.Sizes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterBottomSheet(
    filters: SearchFilters,
    type: SearchType,
    hasQuery: Boolean = true,
    toolOptions: List<String>,
    genreOptions: List<SearchGenreOption>,
    langOptions: List<SearchLangOption>,
    isPremium: Boolean,
    onDismiss: () -> Unit,
    onApply: (SearchFilters) -> Unit,
) {
    var draft by remember { mutableStateOf(filters) }
    var picker by remember { mutableStateOf<Picker?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
    BackHandler(enabled = picker != null) { picker = null }
    // transitionSpec 非组合上下文，动效规格需在组合期提前读取
    val slideInSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val slideOutSpec = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>()
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    AnimatedContent(
        targetState = picker,
        transitionSpec = {
            val forward = targetState != null && initialState == null
            if (forward) {
                (slideInHorizontally(animationSpec = slideInSpec) { it } + fadeIn(animationSpec = fadeSpec))
                    .togetherWith(
                        slideOutHorizontally(animationSpec = slideOutSpec) { -it / 3 } +
                            fadeOut(animationSpec = fadeSpec)
                    )
            } else {
                (slideInHorizontally(animationSpec = slideInSpec) { -it } + fadeIn(animationSpec = fadeSpec))
                    .togetherWith(
                        slideOutHorizontally(animationSpec = slideOutSpec) { it / 3 } +
                            fadeOut(animationSpec = fadeSpec)
                    )
            }
        },
        label = "filterPicker",
    ) { p ->
            when (p) {
                null -> MainFilterContent(
                    draft = draft,
                    type = type,
                    hasQuery = hasQuery,
                    isPremium = isPremium,
                    genreOptions = genreOptions,
                    langOptions = langOptions,
                    onDraftChange = { draft = it },
                    onOpenPicker = { picker = it },
                    onApply = { onApply(draft); onDismiss() },
                    onReset = { draft = SearchFilters() },
                    onDismiss = onDismiss,
                )

                is Picker.Simple -> PickerListContent(
                    title = p.title,
                    labels = p.labels,
                    selected = p.selected,
                    headerIndices = p.headerIndices,
                    onSelect = { idx -> p.onSelect(idx); picker = null },
                    onClose = { picker = null },
                )

                Picker.Duration -> DurationPickerContent(
                    durationBucket = draft.durationBucket,
                    hasCustom = draft.startDate != null || draft.endDate != null,
                    onPick = { bucket ->
                        draft =
                            draft.copy(durationBucket = bucket, startDate = null, endDate = null)
                        picker = null
                    },
                    onOpenCustom = { picker = Picker.DateRange },
                    onClose = { picker = null },
                )

                Picker.DateRange -> DateRangeContent(
                    startDate = draft.startDate,
                    endDate = draft.endDate,
                    onConfirm = { s, e ->
                        draft = draft.copy(durationBucket = null, startDate = s, endDate = e)
                        picker = null
                    },
                    onClose = { picker = null },
                )

                Picker.BodyLength -> BodyLengthPickerContent(
                    unit = draft.bodyLengthUnit,
                    min = draft.bodyLengthMin,
                    max = draft.bodyLengthMax,
                    onPick = { unit, min, max ->
                        draft = draft.copy(
                            bodyLengthUnit = unit.takeIf { it >= 0 },
                            bodyLengthMin = min, bodyLengthMax = max,
                        )
                        picker = null
                    },
                    onClose = { picker = null },
                )

                Picker.Other -> OtherPickerContent(
                    draft = draft,
                    type = type,
                    toolOptions = toolOptions,
                    onConfirm = { ai: AiFilter, r18: R18Filter, originalOnly: Boolean?, replaceableOnly: Boolean?, tool: String? ->
                        draft = draft.copy(
                            aiType = ai, r18Mode = r18,
                            isOriginalOnly = originalOnly, isReplaceableOnly = replaceableOnly,
                            tool = tool,
                        )
                        picker = null
                    },
                    onClose = { picker = null },
                )
            }
        }
    }
}

@Composable
private fun MainFilterContent(
    draft: SearchFilters,
    type: SearchType,
    hasQuery: Boolean,
    isPremium: Boolean,
    genreOptions: List<SearchGenreOption>,
    langOptions: List<SearchLangOption>,
    onDraftChange: (SearchFilters) -> Unit,
    onOpenPicker: (Picker) -> Unit,
    onApply: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    // onClick 非组合上下文，所有 picker 文案需在组合期提前构造
    val isNovel = type == SearchType.NOVEL
    val effectiveTarget = projectedSearchTarget(type, draft.searchTarget)
    val effectiveSort = projectedSearchSort(type, draft.sort)
    val targetOptions = targetSpecs(type)
    val targetPicker = simpleOptionPicker(
        titleRes = R.string.filter_row_target,
        options = targetOptions,
        current = effectiveTarget,
        onSelect = { onDraftChange(draft.copy(searchTarget = it)) },
    )
    val sortOptions = sortSpecs(isPremium)
    val sortPicker = simpleOptionPicker(
        titleRes = R.string.filter_row_sort,
        options = sortOptions,
        current = effectiveSort,
        onSelect = { onDraftChange(draft.withSort(it)) },
    )
    val contentTypePicker = simpleOptionPicker(
        titleRes = R.string.filter_row_content_type,
        options = CONTENT_TYPE_SPECS,
        current = draft.contentType,
        onSelect = { onDraftChange(draft.copy(contentType = it)) },
    )
    val bookmarkPicker = Picker.Simple(
        title = stringResource(R.string.filter_row_bookmark),
        labels = BOOKMARK_VALUES.map { bookmarkSummary(it.takeIf { v -> v > 0 }) },
        selected = BOOKMARK_VALUES.indexOf(draft.bookmarkNumMin ?: 0).coerceAtLeast(0),
        onSelect = { idx -> onDraftChange(draft.copy(bookmarkNumMin = BOOKMARK_VALUES[idx].takeIf { it > 0 })) },
    )
    val keywordBookmarkPicker = Picker.Simple(
        title = stringResource(R.string.filter_row_keyword_bookmark),
        labels = KEYWORD_USERS_VALUES.map { keywordBookmarkSummary(it.takeIf { v -> v > 0 }) },
        selected = KEYWORD_USERS_VALUES.indexOf(draft.keywordUsersBucket ?: 0).coerceAtLeast(0),
        onSelect = { idx -> onDraftChange(draft.copy(keywordUsersBucket = KEYWORD_USERS_VALUES[idx].takeIf { it > 0 })) },
    )
    val genrePicker = allPlusOptionPicker(
        titleRes = R.string.filter_row_genre,
        options = genreOptions,
        labelOf = { it.label ?: "" },
        currentMatch = { it.id == draft.genre },
        hasCurrent = draft.genre != null,
        onSelect = { onDraftChange(draft.copy(genre = it?.id)) },
    )
    val langPicker = allPlusOptionPicker(
        titleRes = R.string.filter_row_lang,
        options = langOptions,
        labelOf = { it.name ?: it.code ?: "" },
        currentMatch = { it.code == draft.lang },
        hasCurrent = draft.lang != null,
        onSelect = { onDraftChange(draft.copy(lang = it?.code)) },
    )
    val ratioPicker = simpleOptionPicker(
        titleRes = R.string.filter_row_ratio,
        options = RATIO_SPECS,
        current = draft.ratioPattern,
        onSelect = { onDraftChange(draft.copy(ratioPattern = it)) },
    )
    val resolutionPicker = simpleOptionPicker(
        titleRes = R.string.filter_row_resolution,
        options = RESOLUTION_SPECS,
        current = draft.resolutionBucket,
        onSelect = { onDraftChange(draft.copy(resolutionBucket = it)) },
    )

    Column(modifier = Modifier.padding(bottom = Spacing.xl)) {
        PickerSheetHeader(
            title = stringResource(R.string.filter_title_default),
            onClose = onDismiss,
            modifier = Modifier.padding(start = Spacing.lgPlus, end = Spacing.md),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lgPlus),
        ) {
            FilterCard(
                icon = Icons.Filled.Tune,
                accent = SettingAccentBlue,
            ) {
                FilterRow(
                    stringResource(R.string.filter_row_target),
                    targetSummary(effectiveTarget)
                ) {
                    onOpenPicker(targetPicker)
                }
                FilterRow(
                    stringResource(R.string.filter_row_sort),
                    sortSummary(effectiveSort)
                ) {
                    onOpenPicker(sortPicker)
                }
            }
            FilterCard(
                icon = Icons.Filled.FilterAlt,
                accent = SettingAccentTeal,
            ) {
                FilterRow(stringResource(R.string.filter_row_duration), durationSummary(draft)) {
                    onOpenPicker(Picker.Duration)
                }
                FilterRow(
                    stringResource(
                        if (isPremium) R.string.filter_row_bookmark else R.string.filter_row_bookmark_premium,
                    ),
                    bookmarkSummary(draft.bookmarkNumMin),
                ) {
                    onOpenPicker(bookmarkPicker)
                }
                FilterRow(
                    stringResource(R.string.filter_row_keyword_bookmark),
                    keywordBookmarkSummary(draft.keywordUsersBucket)
                ) {
                    onOpenPicker(keywordBookmarkPicker)
                }
                if (!isNovel) {
                    FilterRow(
                        stringResource(R.string.filter_row_content_type),
                        contentTypeSummary(draft.contentType)
                    ) {
                        onOpenPicker(contentTypePicker)
                    }
                    FilterRow(
                        stringResource(R.string.filter_row_ratio),
                        ratioSummary(draft.ratioPattern)
                    ) {
                        onOpenPicker(ratioPicker)
                    }
                    FilterRow(
                        stringResource(R.string.filter_row_resolution),
                        resolutionSummary(draft.resolutionBucket)
                    ) {
                        onOpenPicker(resolutionPicker)
                    }
                }
                if (isNovel) {
                    FilterRow(
                        stringResource(R.string.filter_row_genre),
                        genreSummary(draft.genre, genreOptions)
                    ) {
                        onOpenPicker(genrePicker)
                    }
                    FilterRow(
                        stringResource(R.string.filter_row_lang),
                        langSummary(draft.lang, langOptions)
                    ) {
                        onOpenPicker(langPicker)
                    }
                    FilterRow(
                        stringResource(R.string.filter_row_body_length),
                        bodyLengthSummary(draft)
                    ) {
                        onOpenPicker(Picker.BodyLength)
                    }
                }
            }
            FilterCard(
                icon = Icons.Filled.MoreHoriz,
                accent = MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                FilterRow(stringResource(R.string.filter_row_other), otherSummary(draft, type)) {
                    onOpenPicker(Picker.Other)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.lgPlus, end = Spacing.lgPlus),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            FilledTonalButton(
                onClick = onReset,
                enabled = draft != SearchFilters(),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
            ) {
                Text(stringResource(R.string.filter_reset))
            }
            Button(
                onClick = onApply,
                modifier = Modifier
                    .weight(2f)
                    .height(50.dp),
            ) {
                Text(stringResource(if (hasQuery) R.string.search_action else R.string.filter_apply))
            }
        }
    }
}

// 分组图标点缀色由 AccentIconBadge 经 resolveAccent 解析，彩色风格关闭时回退主题主色
@Composable
private fun FilterCard(
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Color = Color.Unspecified,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = Spacing.md),
    ) {
        Column {
            if (icon != null) {
                Row(
                    modifier = Modifier.padding(
                        start = Spacing.lg,
                        end = Spacing.lg,
                        top = Spacing.md,
                        bottom = Spacing.xs,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccentIconBadge(
                        icon = icon,
                        accent = accent,
                        size = Sizes.s28,
                        cornerRadius = 9.dp,
                        iconSize = Sizes.s16,
                    )
                }
            }
            Column(content = content)
        }
    }
}

@Composable
private fun FilterRow(title: String, value: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = Spacing.lg, end = Spacing.lg, top = 13.dp, bottom = 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = Spacing.xs),
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.s20),
            )
        }
        HorizontalDivider(modifier = Modifier.padding(top = 13.dp), thickness = 0.5.dp)
    }
}
