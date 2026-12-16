package com.pixiv.reader.feature.discover.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.component.list.formatDatePickerMillis
import com.pixiv.reader.core.ui.component.list.parseDatePickerMillis
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.discover.R
import com.pixiv.reader.feature.discover.state.AiFilter
import com.pixiv.reader.feature.discover.state.R18Filter
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchType

@Composable
private fun PickerSheetHeader(title: String, onClose: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = Spacing.sm, end = Spacing.lg, bottom = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
    }
}

@Composable
internal fun PickerListContent(
    title: String,
    labels: List<String>,
    selected: Int,
    headerIndices: Set<Int>,
    onSelect: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val haptic = rememberHapticCue()
    val colors = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.lg)) {
        PickerSheetHeader(title = title, onClose = onClose)
        LazyColumn(
            state = rememberLazyListState(initialFirstVisibleItemIndex = (selected - 1).coerceAtLeast(0)),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .padding(horizontal = Spacing.lg)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            items(count = labels.size) { idx ->
                if (idx in headerIndices) {
                    SectionTitle(
                        text = labels[idx],
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(top = Spacing.md).semantics { heading() },
                    )
                } else {
                    val checked = idx == selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = Sizes.s48)
                            .clip(AppShapes.card)
                            .background(if (checked) colors.primaryContainer else colors.surfaceContainer)
                            .selectable(selected = checked, role = Role.RadioButton) {
                                haptic(PixivHaptics.HapticCue.SELECT)
                                onSelect(idx)
                            }
                            .padding(horizontal = Spacing.lg, vertical = Spacing.smPlus),
                    ) {
                        Text(
                            text = labels[idx],
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (checked) colors.onPrimaryContainer else colors.onSurface,
                            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                        if (checked) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = colors.onPrimaryContainer,
                                modifier = Modifier.size(Sizes.s20),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DurationPickerContent(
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
internal fun DateRangeContent(
    startDate: String?,
    endDate: String?,
    onConfirm: (String?, String?) -> Unit,
    onClose: () -> Unit,
) {
    var pickingSlot by remember { mutableStateOf<DateSlot?>(null) }
    var draftStart by remember { mutableStateOf(startDate) }
    var draftEnd by remember { mutableStateOf(endDate) }

    PickerEditor(
        title = stringResource(R.string.filter_date_range),
        onClose = onClose,
        onConfirm = { onConfirm(draftStart, draftEnd) },
    ) {
        val any = stringResource(R.string.filter_unlimited)
        Column(Modifier.clip(AppShapes.large).background(MaterialTheme.colorScheme.surfaceContainer)) {
            FilterRow(stringResource(R.string.filter_date_start), draftStart ?: any, draftStart != null) {
                pickingSlot = DateSlot.START
            }
            FilterRow(stringResource(R.string.filter_date_end), draftEnd ?: any, draftEnd != null) {
                pickingSlot = DateSlot.END
            }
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
private fun PickerEditor(
    title: String,
    onClose: () -> Unit,
    onConfirm: () -> Unit,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = Spacing.lg)) {
        PickerSheetHeader(title, onClose)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .padding(horizontal = Spacing.lg)
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) { content() }
        Button(
            onClick = onConfirm,
            shape = AppShapes.pill,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg).padding(top = Spacing.md)
                .heightIn(min = Sizes.s48),
        ) { Text(stringResource(R.string.common_confirm), fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
internal fun BodyLengthPickerContent(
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
                PixivTextField(
                    value = minInput,
                    onValueChange = { minInput = it },
                    label = stringResource(R.string.filter_body_length_minimum),
                    isError = invalidMin || reversed,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                PixivTextField(
                    value = maxInput,
                    onValueChange = { maxInput = it },
                    label = stringResource(R.string.filter_body_length_maximum),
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
internal fun OtherPickerContent(
    draft: SearchFilters,
    type: SearchType,
    toolOptions: List<String>,
    onConfirm: (SearchFilters) -> Unit,
    onClose: () -> Unit,
) {
    var pending by remember { mutableStateOf(draft) }
    var showToolPicker by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    BackHandler(enabled = showToolPicker) { showToolPicker = false }
    if (showToolPicker) {
        val toolPicker = allPlusOptionPicker(
            titleRes = R.string.filter_row_tool,
            options = toolOptions,
            labelOf = { it },
            currentMatch = { it == pending.tool },
            hasCurrent = pending.tool != null,
            onSelect = { pending = pending.copy(tool = it); showToolPicker = false },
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

    PickerEditor(
        title = stringResource(R.string.filter_row_other),
        onClose = onClose,
        onConfirm = { onConfirm(pending) },
        scrollState = scrollState,
    ) {
        Column {
            SectionTitle(text = stringResource(R.string.filter_ai))
            PillSegmentedRow(
                options = listOf(
                    AiFilter.ALL to R.string.filter_all,
                    AiFilter.HUMAN_ONLY to R.string.filter_ai_human,
                    AiFilter.AI_ONLY to R.string.filter_ai_only,
                ),
                selected = pending.aiType,
                onSelect = { pending = pending.copy(aiType = it) },
            )
        }
        Column {
            SectionTitle(text = stringResource(R.string.filter_r18))
            PillSegmentedRow(
                options = listOf(
                    R18Filter.ALL to R.string.filter_all,
                    R18Filter.SAFE_ONLY to R.string.filter_r18_safe,
                    R18Filter.R18_ONLY to R.string.filter_r18_only,
                ),
                selected = pending.r18Mode,
                onSelect = { pending = pending.copy(r18Mode = it) },
            )
        }
        if (type == SearchType.NOVEL) {
            Column {
                SectionTitle(text = stringResource(R.string.filter_row_novel_switches))
                Column(Modifier.clip(AppShapes.large).background(MaterialTheme.colorScheme.surfaceContainer)) {
                    SwitchRow(stringResource(R.string.filter_original_only), pending.isOriginalOnly == true) { checked ->
                        pending = pending.copy(isOriginalOnly = checked.takeIf { it })
                    }
                    SwitchRow(stringResource(R.string.filter_replaceable_only), pending.isReplaceableOnly == true) { checked ->
                        pending = pending.copy(isReplaceableOnly = checked.takeIf { it })
                    }
                }
            }
        } else {
            Column(Modifier.clip(AppShapes.large).background(MaterialTheme.colorScheme.surfaceContainer)) {
                FilterRow(
                    title = stringResource(R.string.filter_row_tool),
                    value = pending.tool ?: stringResource(R.string.filter_all_summary),
                    active = pending.tool != null,
                ) { showToolPicker = true }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val haptic = rememberHapticCue()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.s48)
            .toggleable(value = checked, role = Role.Switch) {
                haptic(PixivHaptics.HapticCue.TOGGLE)
                onChange(it)
            }
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
