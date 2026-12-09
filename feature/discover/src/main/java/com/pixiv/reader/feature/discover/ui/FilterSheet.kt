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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pixiv.api.model.SearchGenreOption
import com.pixiv.api.model.SearchLangOption
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.feature.discover.R
import com.pixiv.reader.feature.discover.state.AiFilter
import com.pixiv.reader.feature.discover.state.R18Filter
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.core.ui.component.list.formatDatePickerMillis
import com.pixiv.reader.core.ui.component.list.parseDatePickerMillis
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.Sizes

private sealed interface Picker {
    data class Simple(
        val title: String,
        val labels: List<String>,
        val selected: Int,
        val headerIndices: Set<Int> = emptySet(),
        val onSelect: (Int) -> Unit,
    ) : Picker

    data object Duration : Picker
    data object DateRange : Picker
    data object BodyLength : Picker
    data object Other : Picker
}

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
    val targetOptions = targetSpecs(type)
    val targetPicker = simpleOptionPicker(
        titleRes = R.string.filter_row_target,
        options = targetOptions,
        current = draft.searchTarget,
        onSelect = { onDraftChange(draft.copy(searchTarget = it)) },
    )
    val sortOptions = sortSpecs(isPremium)
    val sortPicker = simpleOptionPicker(
        titleRes = R.string.filter_row_sort,
        options = sortOptions,
        current = draft.sort,
        onSelect = { s ->
            // 时间排序与标题简介匹配互斥（400）：选时间排序时匹配方式回退默认
            onDraftChange(
                if (s == "date_desc" || s == "date_asc") draft.copy(sort = s, searchTarget = "partial_match_for_tags")
                else draft.copy(sort = s),
            )
        },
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
                    targetSummary(draft.searchTarget)
                ) {
                    onOpenPicker(targetPicker)
                }
                FilterRow(
                    stringResource(R.string.filter_row_sort),
                    sortSummary(draft.sort)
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

@Composable
private fun PickerSheetHeader(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier.padding(horizontal = Spacing.lgPlus),
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onClose) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.common_close))
        }
    }
}

@Composable
private fun PickerListContent(
    title: String,
    labels: List<String>,
    selected: Int,
    headerIndices: Set<Int>,
    onSelect: (Int) -> Unit,
    onClose: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.xl)) {
        PickerSheetHeader(title = title, onClose = onClose)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lgPlus)
                .verticalScroll(rememberScrollState()),
        ) {
            labels.forEachIndexed { idx, label ->
                if (idx in headerIndices) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = Spacing.mdPlus, bottom = Spacing.xsPlus),
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(idx) }
                            .padding(vertical = Spacing.mdPlus),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        if (idx == selected) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
        }
    }
}

@Composable
private fun DurationPickerContent(
    durationBucket: String?,
    hasCustom: Boolean,
    onPick: (String?) -> Unit,
    onOpenCustom: () -> Unit,
    onClose: () -> Unit,
) {
    val labels = DURATION_SPECS.map { stringResource(it.labelRes) } + stringResource(R.string.filter_duration_custom)
    val customIdx = DURATION_SPECS.size
    val selected = if (durationBucket == null && hasCustom) customIdx else DURATION_SPECS.indexOfValue(durationBucket)
    PickerListContent(
        title = stringResource(R.string.filter_row_duration),
        labels = labels,
        selected = selected,
        headerIndices = emptySet(),
        onSelect = { idx -> if (idx == customIdx) onOpenCustom() else onPick(DURATION_SPECS[idx].value) },
        onClose = onClose,
    )
}

private enum class DateSlot { START, END }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateRangeContent(
    startDate: String?,
    endDate: String?,
    onConfirm: (String?, String?) -> Unit,
    onClose: () -> Unit,
) {
    var pickingSlot by remember { mutableStateOf<DateSlot?>(null) }
    var draftStart by remember { mutableStateOf(startDate) }
    var draftEnd by remember { mutableStateOf(endDate) }

    Column(modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.xl)) {
        PickerSheetHeader(title = stringResource(R.string.filter_date_range), onClose = onClose)
        Column(modifier = Modifier.padding(horizontal = Spacing.lgPlus)) {
            DateFieldRow(stringResource(R.string.filter_date_start), draftStart) {
                pickingSlot = DateSlot.START
            }
            DateFieldRow(stringResource(R.string.filter_date_end), draftEnd) {
                pickingSlot = DateSlot.END
            }
            Button(
                onClick = { onConfirm(draftStart, draftEnd) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.lgPlus)
                    .height(48.dp),
            ) { Text(stringResource(R.string.common_confirm)) }
        }
    }

    pickingSlot?.let { slot ->
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = (if (slot == DateSlot.START) draftStart else draftEnd)?.let(::parseDatePickerMillis),
        )
        DatePickerDialog(
            onDismissRequest = { pickingSlot = null },
            confirmButton = {
                TextButton(onClick = {
                    val date = pickerState.selectedDateMillis?.let(::formatDatePickerMillis)
                    if (slot == DateSlot.START) draftStart = date else draftEnd = date
                    pickingSlot = null
                }) { Text(stringResource(R.string.common_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    pickingSlot = null
                }) { Text(stringResource(R.string.common_cancel)) }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun DateFieldRow(label: String, value: String?, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Spacing.mdPlus),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value ?: stringResource(R.string.filter_unlimited),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    HorizontalDivider(thickness = 0.5.dp)
}

@Composable
private fun BodyLengthPickerContent(
    unit: Int?,
    min: Int?,
    max: Int?,
    onPick: (Int, Int?, Int?) -> Unit,
    onClose: () -> Unit,
) {
    var customUnit by remember { mutableStateOf<Int?>(null) }
    val labels = buildList {
        add(stringResource(R.string.filter_body_length_all))
        BODY_LENGTH_UNITS.forEach { spec ->
            add(stringResource(spec.sectionRes))
            spec.buckets.forEach { add(stringResource(it.labelRes)) }
            add(stringResource(spec.customLabelRes))
        }
    }
    val headers = BODY_LENGTH_UNITS.indices.map { 1 + it * BODY_LENGTH_STRIDE }.toSet()

    PickerListContent(
        title = stringResource(R.string.filter_row_body_length),
        labels = labels,
        selected = bodyLengthSelectedIdx(unit, min, max),
        headerIndices = headers,
        onSelect = { idx -> handleBodyLengthPick(idx, onPick) { customUnit = it } },
        onClose = onClose,
    )

    // 只预填同单位的范围，避免把字符数带入阅读分钟等字段。
    customUnit?.let { selectedUnit ->
        BodyLengthRangeDialog(
            unit = selectedUnit,
            initialMin = min.takeIf { unit == selectedUnit },
            initialMax = max.takeIf { unit == selectedUnit },
            onDismiss = { customUnit = null },
            onConfirm = { lower, upper ->
                customUnit = null
                onPick(selectedUnit, lower, upper)
            },
        )
    }
}

@Composable
private fun BodyLengthRangeDialog(
    unit: Int,
    initialMin: Int?,
    initialMax: Int?,
    onDismiss: () -> Unit,
    onConfirm: (Int?, Int?) -> Unit,
) {
    var minInput by remember { mutableStateOf(initialMin?.toString().orEmpty()) }
    var maxInput by remember { mutableStateOf(initialMax?.toString().orEmpty()) }
    val min = minInput.trim().toIntOrNull()?.takeIf { it > 0 }
    val max = maxInput.trim().toIntOrNull()?.takeIf { it > 0 }
    val invalidMin = minInput.isNotBlank() && min == null
    val invalidMax = maxInput.isNotBlank() && max == null
    val reversed = min != null && max != null && min > max
    val valid = !invalidMin && !invalidMax && !reversed && (min != null || max != null)
    val title = BODY_LENGTH_UNITS.getOrElse(unit) { BODY_LENGTH_UNITS.last() }.customLabelRes

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    stringResource(
                        if (unit == 2) R.string.filter_body_length_minutes_hint
                        else R.string.filter_body_length_bounds_hint,
                    ),
                )
                OutlinedTextField(
                    value = minInput,
                    onValueChange = { minInput = it },
                    label = { Text(stringResource(R.string.filter_body_length_minimum)) },
                    singleLine = true,
                    isError = invalidMin || reversed,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = maxInput,
                    onValueChange = { maxInput = it },
                    label = { Text(stringResource(R.string.filter_body_length_maximum)) },
                    singleLine = true,
                    isError = invalidMax || reversed,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (valid) onConfirm(min, max) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (invalidMin || invalidMax || reversed) {
                    Text(
                        text = stringResource(R.string.filter_body_length_invalid_bounds),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onConfirm(min, max) }) {
                Text(stringResource(R.string.common_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

private fun bodyLengthSelectedIdx(unit: Int?, min: Int?, max: Int?): Int {
    val spec = unit?.let { BODY_LENGTH_UNITS.getOrNull(it) } ?: return 0
    val base = 1 + unit * BODY_LENGTH_STRIDE
    val b = spec.buckets.indexOfFirst { it.min == min && it.max == max }
    return if (b >= 0) base + 1 + b else base + 1 + spec.buckets.size
}

private fun handleBodyLengthPick(
    idx: Int,
    onPick: (Int, Int?, Int?) -> Unit,
    onPickCustom: (Int) -> Unit,
) {
    if (idx == 0) {
        onPick(-1, null, null) // -1 表示不限（清空 unit）
        return
    }
    val unit = (idx - 1) / BODY_LENGTH_STRIDE
    val offset = (idx - 1) % BODY_LENGTH_STRIDE
    val spec = BODY_LENGTH_UNITS.getOrNull(unit) ?: return
    when {
        offset in 1..spec.buckets.size -> {
            val b = spec.buckets[offset - 1]
            onPick(unit, b.min, b.max)
        }
        offset == spec.buckets.size + 1 -> onPickCustom(unit)
    }
}

@Composable
private fun OtherSectionTitle(textRes: Int) {
    SectionTitle(
        text = stringResource(textRes),
        modifier = Modifier.padding(top = Spacing.lg),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun OtherPickerContent(
    draft: SearchFilters,
    type: SearchType,
    toolOptions: List<String>,
    onConfirm: (ai: AiFilter, r18: R18Filter, originalOnly: Boolean?, replaceableOnly: Boolean?, tool: String?) -> Unit,
    onClose: () -> Unit,
) {
    var ai by remember { mutableStateOf(draft.aiType) }
    var r18 by remember { mutableStateOf(draft.r18Mode) }
    var originalOnly by remember { mutableStateOf(draft.isOriginalOnly == true) }
    var replaceableOnly by remember { mutableStateOf(draft.isReplaceableOnly == true) }
    var tool by remember { mutableStateOf(draft.tool) }
    var showToolPicker by remember { mutableStateOf(false) }
    val isNovel = type == SearchType.NOVEL

    if (showToolPicker) {
        val toolPicker = allPlusOptionPicker(
            titleRes = R.string.filter_row_tool,
            options = toolOptions,
            labelOf = { it },
            currentMatch = { it == tool },
            hasCurrent = tool != null,
            onSelect = { tool = it; showToolPicker = false },
        )
        PickerListContent(
            title = toolPicker.title,
            labels = toolPicker.labels,
            selected = toolPicker.selected,
            headerIndices = emptySet(),
            onSelect = toolPicker.onSelect,
            onClose = { showToolPicker = false },
        )
        return
    }

    Column(modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.xl)) {
        PickerSheetHeader(title = stringResource(R.string.filter_row_other), onClose = onClose)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lgPlus)
                .verticalScroll(rememberScrollState()),
        ) {
            OtherSectionTitle(R.string.filter_ai)
            PillSegmentedRow(
                options = listOf(
                    AiFilter.ALL to R.string.filter_all,
                    AiFilter.HUMAN_ONLY to R.string.filter_ai_human,
                    AiFilter.AI_ONLY to R.string.filter_ai_only,
                ),
                selected = ai,
                onSelect = { ai = it },
                modifier = Modifier.fillMaxWidth(),
            )

            if (!isNovel) {
                OtherSectionTitle(R.string.filter_row_tool)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showToolPicker = true }
                        .padding(vertical = Spacing.mdPlus),
                ) {
                    Text(
                        text = stringResource(R.string.filter_row_tool),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = tool ?: stringResource(R.string.filter_all_summary),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (isNovel) {
                OtherSectionTitle(R.string.filter_row_novel_switches)
                SwitchRow(stringResource(R.string.filter_original_only), originalOnly) { originalOnly = it }
                SwitchRow(stringResource(R.string.filter_replaceable_only), replaceableOnly) { replaceableOnly = it }
            }

            OtherSectionTitle(R.string.filter_r18)
            PillSegmentedRow(
                options = listOf(
                    R18Filter.ALL to R.string.filter_all,
                    R18Filter.SAFE_ONLY to R.string.filter_r18_safe,
                    R18Filter.R18_ONLY to R.string.filter_r18_only,
                ),
                selected = r18,
                onSelect = { r18 = it },
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = {
                    onConfirm(
                        ai, r18,
                        if (isNovel) originalOnly else null,
                        if (isNovel) replaceableOnly else null,
                        if (isNovel) null else tool,
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.lgPlus)
                    .height(48.dp),
            ) { Text(stringResource(R.string.common_confirm)) }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = Spacing.smPlus),
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private data class OptionSpec<out T>(val value: T, val labelRes: Int)

private fun <T> List<OptionSpec<T>>.indexOfValue(value: T): Int =
    indexOfFirst { it.value == value }.coerceAtLeast(0)

@Composable
private fun <T> List<OptionSpec<T>>.labelFor(value: T, fallbackRes: Int): String =
    stringResource(firstOrNull { it.value == value }?.labelRes ?: fallbackRes)

@Composable
private fun <T> simpleOptionPicker(
    titleRes: Int,
    options: List<OptionSpec<T>>,
    current: T,
    onSelect: (T) -> Unit,
): Picker.Simple = Picker.Simple(
    title = stringResource(titleRes),
    labels = options.map { stringResource(it.labelRes) },
    selected = options.indexOfValue(current),
    onSelect = { idx -> onSelect(options[idx].value) },
)

@Composable
private fun <T> allPlusOptionPicker(
    titleRes: Int,
    options: List<T>,
    labelOf: (T) -> String,
    currentMatch: (T) -> Boolean,
    hasCurrent: Boolean,
    onSelect: (T?) -> Unit,
): Picker.Simple = Picker.Simple(
    title = stringResource(titleRes),
    labels = listOf(stringResource(R.string.filter_all_summary)) + options.map(labelOf),
    selected = if (!hasCurrent) 0 else options.indexOfFirst(currentMatch).let { if (it < 0) 0 else it + 1 },
    onSelect = { idx -> onSelect(if (idx == 0) null else options.getOrNull(idx - 1)) },
)

@Composable
internal fun targetSummary(target: String): String =
    ALL_TARGET_SPECS.labelFor(target, R.string.filter_match_partial)

private fun targetSpecs(type: SearchType): List<OptionSpec<String>> =
    if (type == SearchType.NOVEL) NOVEL_TARGET_SPECS else ILLUST_TARGET_SPECS

@Composable
internal fun sortSummary(sort: String): String =
    ALL_SORT_SPECS.labelFor(sort, R.string.filter_popular)

private fun sortSpecs(isPremium: Boolean): List<OptionSpec<String>> =
    if (isPremium) ALL_SORT_SPECS else ALL_SORT_SPECS.take(4)

@Composable
internal fun contentTypeSummary(value: String?): String =
    CONTENT_TYPE_SPECS.labelFor(value, R.string.filter_content_default)

@Composable
internal fun durationSummary(f: SearchFilters): String =
    DURATION_SPECS.firstOrNull { it.value != null && it.value == f.durationBucket }?.let { stringResource(it.labelRes) }
        ?: if (f.startDate != null || f.endDate != null) "${f.startDate ?: "—"} → ${f.endDate ?: "—"}"
        else stringResource(R.string.filter_duration_all)

@Composable
internal fun bookmarkSummary(min: Int?): String =
    if (min == null || min <= 0) stringResource(R.string.filter_unlimited)
    else stringResource(R.string.filter_bookmark_min_fmt, min)

@Composable
internal fun keywordBookmarkSummary(bucket: Int?): String =
    if (bucket == null || bucket <= 0) stringResource(R.string.filter_unlimited)
    else stringResource(R.string.filter_keyword_bucket_fmt, bucket)

@Composable
internal fun genreSummary(genre: Int?, options: List<SearchGenreOption>): String =
    genre?.let { id -> options.firstOrNull { it.id == id }?.label } ?: stringResource(R.string.filter_all_summary)

@Composable
internal fun langSummary(lang: String?, options: List<SearchLangOption>): String =
    lang?.let { code -> options.firstOrNull { it.code == code }?.name ?: code } ?: stringResource(R.string.filter_all_summary)

@Composable
internal fun ratioSummary(pattern: String?): String =
    RATIO_SPECS.labelFor(pattern, R.string.filter_all_summary)

@Composable
internal fun resolutionSummary(bucket: String?): String =
    RESOLUTION_SPECS.labelFor(bucket, R.string.filter_all_summary)

@Composable
internal fun bodyLengthSummary(f: SearchFilters): String {
    val unit = f.bodyLengthUnit ?: return stringResource(R.string.filter_body_length_all)
    val spec = BODY_LENGTH_UNITS.getOrElse(unit) { BODY_LENGTH_UNITS.last() }
    return spec.buckets.firstOrNull { it.min == f.bodyLengthMin && it.max == f.bodyLengthMax }
        ?.let { stringResource(it.labelRes) }
        ?: stringResource(spec.customFmtRes, rangeText(f.bodyLengthMin, f.bodyLengthMax))
}

private fun rangeText(min: Int?, max: Int?): String = when {
    min != null && max != null -> "$min–$max"
    min != null -> "≥$min"
    max != null -> "≤$max"
    else -> "—"
}

@Composable
private fun otherSummary(f: SearchFilters, type: SearchType): String {
    val isNovel = type == SearchType.NOVEL
    val flags = buildList {
        when (f.aiType) {
            AiFilter.HUMAN_ONLY -> add(stringResource(R.string.filter_ai_human))
            AiFilter.AI_ONLY -> add(stringResource(R.string.filter_ai_only))
            else -> {}
        }
        when (f.r18Mode) {
            R18Filter.SAFE_ONLY -> add(stringResource(R.string.filter_r18_safe))
            R18Filter.R18_ONLY -> add(stringResource(R.string.filter_r18_only))
            else -> {}
        }
        if (!isNovel && f.tool != null) add(f.tool)
        if (isNovel && f.isOriginalOnly == true) add(stringResource(R.string.filter_original_only))
        if (isNovel && f.isReplaceableOnly == true) add(stringResource(R.string.filter_replaceable_only))
    }
    return if (flags.isEmpty()) stringResource(R.string.filter_other_none) else flags.joinToString(" · ")
}

private val ILLUST_TARGET_SPECS = listOf(
    OptionSpec("partial_match_for_tags", R.string.filter_match_partial),
    OptionSpec("exact_match_for_tags", R.string.filter_match_exact),
    OptionSpec("title_and_caption", R.string.filter_match_title),
)
private val NOVEL_TARGET_SPECS = listOf(
    OptionSpec("partial_match_for_tags", R.string.filter_match_partial),
    OptionSpec("exact_match_for_tags", R.string.filter_match_exact),
    OptionSpec("text", R.string.filter_match_text),
    OptionSpec("keyword", R.string.filter_match_keyword),
)
private val ALL_TARGET_SPECS = ILLUST_TARGET_SPECS + NOVEL_TARGET_SPECS.drop(2)

private val ALL_SORT_SPECS = listOf(
    OptionSpec("popular_preview", R.string.filter_sort_preview),
    OptionSpec("date_desc", R.string.filter_latest),
    OptionSpec("date_asc", R.string.filter_oldest),
    OptionSpec("popular_desc", R.string.filter_popular),
    OptionSpec("popular_male_desc", R.string.filter_sort_male),
    OptionSpec("popular_female_desc", R.string.filter_sort_female),
)

private val CONTENT_TYPE_SPECS = listOf(
    OptionSpec(null, R.string.filter_content_default),
    OptionSpec("illust_and_ugoira", R.string.filter_content_illust_ugoira),
    OptionSpec("illust", R.string.filter_content_illust),
    OptionSpec("ugoira", R.string.filter_content_ugoira),
    OptionSpec("manga", R.string.filter_content_manga),
)

private val BOOKMARK_VALUES =
    listOf(0, 100, 500, 1000, 2000, 5000, 7500, 10000, 20000, 30000, 50000, 100000)

private val KEYWORD_USERS_VALUES =
    listOf(0, 500, 1000, 2000, 5000, 7500, 10000, 20000, 50000, 100000)

private val RATIO_SPECS = listOf(
    OptionSpec(null, R.string.filter_all_summary),
    OptionSpec("landscape", R.string.filter_ratio_landscape),
    OptionSpec("portrait", R.string.filter_ratio_portrait),
    OptionSpec("square", R.string.filter_ratio_square),
)

private val RESOLUTION_SPECS = listOf(
    OptionSpec(null, R.string.filter_all_summary),
    OptionSpec("Above3000", R.string.filter_resolution_above_3000),
    OptionSpec("Between1000And2999", R.string.filter_resolution_1000_2999),
    OptionSpec("Below1000", R.string.filter_resolution_below_1000),
)

private val DURATION_SPECS = listOf(
    OptionSpec(null, R.string.filter_duration_all),
    OptionSpec("Last24Hours", R.string.filter_duration_24h),
    OptionSpec("LastWeek", R.string.filter_duration_week),
    OptionSpec("LastMonth", R.string.filter_duration_month),
    OptionSpec("LastHalfYear", R.string.filter_duration_half_year),
    OptionSpec("LastYear", R.string.filter_duration_year),
)

private data class RangeSpec(val min: Int?, val max: Int?, val labelRes: Int)

private data class BodyLengthUnitSpec(
    val sectionRes: Int,
    val customLabelRes: Int,
    val customFmtRes: Int,
    val buckets: List<RangeSpec>,
)

private const val BODY_LENGTH_STRIDE = 6

private val BODY_LENGTH_UNITS = listOf(
    BodyLengthUnitSpec(
        sectionRes = R.string.filter_body_length_section_char,
        customLabelRes = R.string.filter_body_length_custom_char,
        customFmtRes = R.string.filter_body_length_custom_char_fmt,
        buckets = listOf(
            RangeSpec(null, 4999, R.string.filter_char_micro),
            RangeSpec(5000, 19999, R.string.filter_char_short),
            RangeSpec(20000, 79999, R.string.filter_char_medium),
            RangeSpec(80000, null, R.string.filter_char_long),
        ),
    ),
    BodyLengthUnitSpec(
        sectionRes = R.string.filter_body_length_section_word,
        customLabelRes = R.string.filter_body_length_custom_word,
        customFmtRes = R.string.filter_body_length_custom_word_fmt,
        buckets = listOf(
            RangeSpec(null, 4999, R.string.filter_word_below_5000),
            RangeSpec(5000, 19999, R.string.filter_word_5000_19999),
            RangeSpec(20000, 79999, R.string.filter_word_20000_79999),
            RangeSpec(80000, null, R.string.filter_word_above_80000),
        ),
    ),
    BodyLengthUnitSpec(
        sectionRes = R.string.filter_body_length_section_time,
        customLabelRes = R.string.filter_reading_time_custom,
        customFmtRes = R.string.filter_reading_time_custom_fmt,
        buckets = listOf(
            RangeSpec(null, 9, R.string.filter_time_under_10),
            RangeSpec(10, 59, R.string.filter_time_10_59),
            RangeSpec(60, 179, R.string.filter_time_60_179),
            RangeSpec(180, null, R.string.filter_time_above_180),
        ),
    ),
)
