package com.pixiv.reader.feature.discover.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.feature.discover.R
import com.pixiv.reader.feature.discover.state.AiFilter
import com.pixiv.reader.feature.discover.state.R18Filter
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.core.ui.component.list.formatDatePickerMillis
import com.pixiv.reader.core.ui.component.list.parseDatePickerMillis
import com.pixiv.reader.core.ui.theme.Spacing

@Composable
internal fun PickerSheetHeader(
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
internal fun PickerListContent(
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
internal fun OtherPickerContent(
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
