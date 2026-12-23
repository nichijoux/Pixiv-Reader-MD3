package com.pixiv.reader.feature.discover.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pixiv.api.model.SearchGenreOption
import com.pixiv.api.model.SearchLangOption
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.feature.discover.R
import com.pixiv.reader.feature.discover.state.AiFilter
import com.pixiv.reader.feature.discover.state.R18Filter
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.feature.discover.state.projectedSearchSort

internal sealed interface Picker {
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

internal data class OptionSpec<out T>(val value: T, val labelRes: UiStringId)

internal fun <T> List<OptionSpec<T>>.indexOfValue(value: T): Int =
    indexOfFirst { it.value == value }.coerceAtLeast(0)

@Composable
private fun <T> List<OptionSpec<T>>.labelFor(value: T, fallbackRes: UiStringId): String =
    stringResource(firstOrNull { it.value == value }?.labelRes ?: fallbackRes)

@Composable
internal fun <T> simpleOptionPicker(
    titleRes: UiStringId,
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
internal fun <T> allPlusOptionPicker(
    titleRes: UiStringId,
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

internal fun targetSpecs(type: SearchType): List<OptionSpec<String>> =
    if (type == SearchType.NOVEL) NOVEL_TARGET_SPECS else ILLUST_TARGET_SPECS

@Composable
internal fun sortSummary(sort: String): String =
    ALL_SORT_SPECS.labelFor(sort, R.string.filter_popular)

internal fun sortSpecs(type: SearchType, isPremium: Boolean): List<OptionSpec<String>> =
    if (isPremium) ALL_SORT_SPECS.filter { projectedSearchSort(type, it.value) == it.value }
    else ALL_SORT_SPECS.take(4)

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
    if (min == null || min <= 0) stringResource(R.string.filter_all_summary)
    else stringResource(R.string.filter_bookmark_min_fmt, min)

@Composable
internal fun keywordBookmarkSummary(bucket: Int?): String =
    if (bucket == null || bucket <= 0) stringResource(R.string.filter_all_summary)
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
    val unit = f.bodyLengthUnit ?: return stringResource(R.string.filter_all_summary)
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
internal fun otherSummary(f: SearchFilters, type: SearchType): String? {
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
    return if (flags.isEmpty()) null else flags.joinToString(" · ")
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

internal val CONTENT_TYPE_SPECS = listOf(
    OptionSpec(null, R.string.filter_content_default),
    OptionSpec("illust_and_ugoira", R.string.filter_content_illust_ugoira),
    OptionSpec("illust", R.string.filter_content_illust),
    OptionSpec("ugoira", R.string.filter_content_ugoira),
    OptionSpec("manga", R.string.filter_content_manga),
)

internal val BOOKMARK_VALUES =
    listOf(0, 100, 500, 1000, 2000, 5000, 7500, 10000, 20000, 30000, 50000, 100000)

internal val KEYWORD_USERS_VALUES =
    listOf(0, 500, 1000, 2000, 5000, 7500, 10000, 20000, 50000, 100000)

internal val RATIO_SPECS = listOf(
    OptionSpec(null, R.string.filter_all_summary),
    OptionSpec("landscape", R.string.filter_ratio_landscape),
    OptionSpec("portrait", R.string.filter_ratio_portrait),
    OptionSpec("square", R.string.filter_ratio_square),
)

internal val RESOLUTION_SPECS = listOf(
    OptionSpec(null, R.string.filter_all_summary),
    OptionSpec("Above3000", R.string.filter_resolution_above_3000),
    OptionSpec("Between1000And2999", R.string.filter_resolution_1000_2999),
    OptionSpec("Below1000", R.string.filter_resolution_below_1000),
)

internal val DURATION_SPECS = listOf(
    OptionSpec(null, R.string.filter_duration_all),
    OptionSpec("Last24Hours", R.string.filter_duration_24h),
    OptionSpec("LastWeek", R.string.filter_duration_week),
    OptionSpec("LastMonth", R.string.filter_duration_month),
    OptionSpec("LastHalfYear", R.string.filter_duration_half_year),
    OptionSpec("LastYear", R.string.filter_duration_year),
)

internal data class RangeSpec(val min: Int?, val max: Int?, val labelRes: UiStringId)

internal data class BodyLengthUnitSpec(
    val sectionRes: UiStringId,
    val customLabelRes: UiStringId,
    val customFmtRes: UiStringId,
    val buckets: List<RangeSpec>,
)

internal const val BODY_LENGTH_STRIDE = 6

internal val BODY_LENGTH_UNITS = listOf(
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
