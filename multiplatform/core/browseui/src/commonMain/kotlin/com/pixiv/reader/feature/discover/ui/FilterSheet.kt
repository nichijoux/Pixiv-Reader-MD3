package com.pixiv.reader.feature.discover.ui

import com.pixiv.reader.shared.design.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pixiv.reader.shared.SearchGenreOption
import com.pixiv.reader.shared.SearchLangOption
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.PixivBottomSheet
import com.pixiv.reader.core.ui.component.input.PixivSheetHeader
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.feature.discover.state.labelRes
import com.pixiv.reader.feature.discover.state.contentTypeQuery
import com.pixiv.reader.feature.discover.state.projectedSearchSort
import com.pixiv.reader.feature.discover.state.projectedSearchTarget
import com.pixiv.reader.feature.discover.state.withSort
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun FilterBottomSheet(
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

    val mainScroll = rememberScrollState()
    val closePicker = { picker = if (picker == Picker.DateRange) Picker.Duration else null }

    PixivBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 560.dp),
    ) {
        BackHandler(enabled = picker != null, onBack = closePicker)
        val slideInSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
        val slideOutSpec = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>()
        val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        AnimatedContent(
            targetState = picker,
            transitionSpec = {
                val forward = initialState == null || targetState == Picker.DateRange
                val direction = if (forward) 1 else -1
                (slideInHorizontally(animationSpec = slideInSpec) { it * direction } +
                    fadeIn(animationSpec = fadeSpec)).togetherWith(
                    slideOutHorizontally(animationSpec = slideOutSpec) { -it * direction / 3 } +
                        fadeOut(animationSpec = fadeSpec),
                )
            },
            label = "filterPicker",
        ) { p ->
            when (p) {
                null -> MainFilterContent(
                    draft = draft,
                    type = type,
                    hasQuery = hasQuery,
                    scrollState = mainScroll,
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
                    onClose = closePicker,
                )

                Picker.Duration -> DurationPickerContent(
                    durationBucket = draft.durationBucket,
                    hasCustom = draft.startDate != null || draft.endDate != null,
                    onPick = { bucket ->
                        draft = draft.copy(durationBucket = bucket, startDate = null, endDate = null)
                        picker = null
                    },
                    onOpenCustom = { picker = Picker.DateRange },
                    onClose = closePicker,
                )

                Picker.DateRange -> DateRangeContent(
                    startDate = draft.startDate,
                    endDate = draft.endDate,
                    onConfirm = { s, e ->
                        draft = draft.copy(durationBucket = null, startDate = s, endDate = e)
                        picker = null
                    },
                    onClose = closePicker,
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
                    onClose = closePicker,
                )

                Picker.Other -> OtherPickerContent(
                    draft = draft,
                    type = type,
                    toolOptions = toolOptions,
                    onConfirm = { draft = it; picker = null },
                    onClose = closePicker,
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
    scrollState: ScrollState,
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
        titleRes = Res.string.filter_row_target,
        options = targetOptions,
        current = effectiveTarget,
        onSelect = { onDraftChange(draft.copy(searchTarget = it)) },
    )
    val sortOptions = sortSpecs(type, isPremium)
    val sortPicker = simpleOptionPicker(
        titleRes = Res.string.filter_row_sort,
        options = sortOptions,
        current = effectiveSort,
        onSelect = { onDraftChange(draft.withSort(it)) },
    )
    val contentTypePicker = simpleOptionPicker(
        titleRes = Res.string.filter_row_content_type,
        options = CONTENT_TYPE_SPECS,
        current = draft.contentType,
        onSelect = { onDraftChange(draft.copy(contentType = it)) },
    )
    val bookmarkPicker = Picker.Simple(
        title = stringResource(Res.string.filter_row_bookmark),
        labels = BOOKMARK_VALUES.map { bookmarkSummary(it.takeIf { v -> v > 0 }) },
        selected = BOOKMARK_VALUES.indexOf(draft.bookmarkNumMin ?: 0).coerceAtLeast(0),
        onSelect = { idx -> onDraftChange(draft.copy(bookmarkNumMin = BOOKMARK_VALUES[idx].takeIf { it > 0 })) },
    )
    val keywordBookmarkPicker = Picker.Simple(
        title = stringResource(Res.string.filter_row_keyword_bookmark),
        labels = KEYWORD_USERS_VALUES.map { keywordBookmarkSummary(it.takeIf { v -> v > 0 }) },
        selected = KEYWORD_USERS_VALUES.indexOf(draft.keywordUsersBucket ?: 0).coerceAtLeast(0),
        onSelect = { idx -> onDraftChange(draft.copy(keywordUsersBucket = KEYWORD_USERS_VALUES[idx].takeIf { it > 0 })) },
    )
    val genrePicker = allPlusOptionPicker(
        titleRes = Res.string.filter_row_genre,
        options = genreOptions,
        labelOf = { it.label ?: "" },
        currentMatch = { it.id == draft.genre },
        hasCurrent = draft.genre != null,
        onSelect = { onDraftChange(draft.copy(genre = it?.id)) },
    )
    val langPicker = allPlusOptionPicker(
        titleRes = Res.string.filter_row_lang,
        options = langOptions,
        labelOf = { it.name ?: it.code ?: "" },
        currentMatch = { it.code == draft.lang },
        hasCurrent = draft.lang != null,
        onSelect = { onDraftChange(draft.copy(lang = it?.code)) },
    )
    val ratioPicker = simpleOptionPicker(
        titleRes = Res.string.filter_row_ratio,
        options = RATIO_SPECS,
        current = draft.ratioPattern,
        onSelect = { onDraftChange(draft.copy(ratioPattern = it)) },
    )
    val resolutionPicker = simpleOptionPicker(
        titleRes = Res.string.filter_row_resolution,
        options = RESOLUTION_SPECS,
        current = draft.resolutionBucket,
        onSelect = { onDraftChange(draft.copy(resolutionBucket = it)) },
    )

    val defaults = SearchFilters()
    val count = activeSearchFilters(type, draft, genreOptions, langOptions).size
    val typeName = stringResource(type.labelRes)
    val other = otherSummary(draft, type)
    Column(Modifier.fillMaxWidth().padding(bottom = Spacing.lg)) {
        Row(
            modifier = Modifier.padding(start = Spacing.lgPlus, end = Spacing.md, bottom = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PixivSheetHeader(
                title = stringResource(Res.string.filter_title_default),
                icon = Icons.Filled.FilterList,
                accent = SettingAccentBlue,
                modifier = Modifier.weight(1f).semantics { heading() },
                subtitle = if (count == 0) typeName else stringResource(Res.string.filter_active_summary, typeName, count),
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.common_close))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(scrollState)
                .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            FilterSection(
                title = stringResource(Res.string.filter_section_search),
                icon = Icons.Filled.Tune,
                accent = SettingAccentBlue,
            ) {
                FilterRow(targetPicker.title, targetSummary(effectiveTarget), effectiveTarget != defaults.searchTarget) {
                    onOpenPicker(targetPicker)
                }
                FilterRow(sortPicker.title, sortSummary(effectiveSort), effectiveSort != defaults.sort) {
                    onOpenPicker(sortPicker)
                }
            }
            FilterSection(
                title = stringResource(Res.string.filter_section_posting),
                icon = Icons.Filled.Bookmark,
                accent = SettingAccentTeal,
            ) {
                FilterRow(
                    stringResource(Res.string.filter_row_duration),
                    durationSummary(draft),
                    draft.durationBucket != null || draft.startDate != null || draft.endDate != null,
                ) { onOpenPicker(Picker.Duration) }
                FilterRow(
                    if (isPremium) bookmarkPicker.title else stringResource(Res.string.filter_row_bookmark_premium),
                    bookmarkSummary(draft.bookmarkNumMin),
                    draft.bookmarkNumMin != null,
                ) { onOpenPicker(bookmarkPicker) }
                FilterRow(
                    keywordBookmarkPicker.title,
                    keywordBookmarkSummary(draft.keywordUsersBucket),
                    draft.keywordUsersBucket != null,
                ) { onOpenPicker(keywordBookmarkPicker) }
            }
            FilterSection(
                title = stringResource(Res.string.filter_section_content),
                icon = if (isNovel) Icons.AutoMirrored.Filled.MenuBook else Icons.Filled.Image,
                accent = SettingAccentViolet,
            ) {
                if (isNovel) {
                    FilterRow(genrePicker.title, genreSummary(draft.genre, genreOptions), draft.genre != null) {
                        onOpenPicker(genrePicker)
                    }
                }
                // 插画请求也会沿用小说设置的语种，已带入时保留清除入口。
                if (isNovel || draft.lang != null) {
                    FilterRow(langPicker.title, langSummary(draft.lang, langOptions), draft.lang != null) {
                        onOpenPicker(langPicker)
                    }
                }
                if (isNovel) {
                    FilterRow(
                        stringResource(Res.string.filter_row_body_length),
                        bodyLengthSummary(draft),
                        draft.bodyLengthUnit != null && (draft.bodyLengthMin != null || draft.bodyLengthMax != null),
                    ) { onOpenPicker(Picker.BodyLength) }
                } else {
                    FilterRow(
                        contentTypePicker.title,
                        contentTypeSummary(draft.contentType),
                        contentTypeQuery(draft.contentType) != null,
                    ) { onOpenPicker(contentTypePicker) }
                    FilterRow(ratioPicker.title, ratioSummary(draft.ratioPattern), draft.ratioPattern != null) {
                        onOpenPicker(ratioPicker)
                    }
                    FilterRow(
                        resolutionPicker.title,
                        resolutionSummary(draft.resolutionBucket),
                        draft.resolutionBucket != null,
                    ) { onOpenPicker(resolutionPicker) }
                }
                FilterRow(
                    stringResource(Res.string.filter_row_other),
                    other ?: stringResource(Res.string.filter_other_none),
                    other != null,
                ) { onOpenPicker(Picker.Other) }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg).padding(top = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val padding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm)
            FilledTonalButton(
                onClick = onReset,
                enabled = draft != defaults,
                modifier = Modifier.weight(1f).heightIn(min = Sizes.s48),
                shape = AppShapes.pill,
                contentPadding = padding,
            ) {
                Text(stringResource(Res.string.filter_reset), textAlign = TextAlign.Center)
            }
            Button(
                onClick = onApply,
                modifier = Modifier.weight(1.5f).heightIn(min = Sizes.s48),
                shape = AppShapes.pill,
                contentPadding = padding,
            ) {
                Text(
                    stringResource(if (hasQuery) Res.string.search_action else Res.string.filter_apply),
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun FilterSection(
    title: String,
    icon: ImageVector,
    accent: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        SectionTitle(
            text = title,
            icon = icon,
            accent = accent,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.semantics { heading() },
        )
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = AppShapes.large,
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FilterRow(title: String, value: String, active: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = rememberHapticCue()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.s48)
            .pressScale(interaction)
            .clip(AppShapes.card)
            .clickable(
                role = Role.Button,
                interactionSource = interaction,
                indication = ripple(color = MaterialTheme.colorScheme.primary),
            ) {
                haptic(PixivHaptics.HapticCue.SELECT)
                onClick()
            }
            .padding(horizontal = Spacing.lg, vertical = Spacing.smPlus),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(end = Spacing.sm).align(Alignment.CenterVertically),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Sizes.s20),
        )
    }
}
