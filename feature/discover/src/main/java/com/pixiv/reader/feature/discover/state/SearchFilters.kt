package com.pixiv.reader.feature.discover.state

import androidx.annotation.Keep

/**
 * sort: popular_preview（一次性热门预览）/ date_desc / date_asc / popular_desc /
 * popular_male_desc / popular_female_desc（后两者仅插画且需会员，见 DiscoverViewModel 降级）。
 */
@Keep
data class SearchFilters(
    val sort: String = "popular_desc",
    val searchTarget: String = "partial_match_for_tags",
    val bookmarkNumMin: Int? = null,
    /** 「Xusers入り」关键词后缀档，与 bookmarkNumMin 独立并存（非会员可用）。 */
    val keywordUsersBucket: Int? = null,
    val tool: String? = null,
    val genre: Int? = null,
    val lang: String? = null,
    /** 投稿期间相对预设档，与 startDate/endDate（YYYY-MM-DD）互斥，请求时按 today−N 计算。 */
    val durationBucket: String? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val aiType: AiFilter = AiFilter.ALL,
    val r18Mode: R18Filter = R18Filter.ALL,
    val ratioPattern: String? = null,
    val resolutionBucket: String? = null,
    /** null 与 "illust_and_manga_and_ugoira" 等价，请求侧不传。 */
    val contentType: String? = null,
    /** 正文长度单位（仅小说）：0=文字数 / 1=单词数 / 2=阅读用时（分钟）。 */
    val bodyLengthUnit: Int? = null,
    val bodyLengthMin: Int? = null,
    val bodyLengthMax: Int? = null,
    val isOriginalOnly: Boolean? = null,
    val isReplaceableOnly: Boolean? = null,
)

/** [wire] 为 UserPreferences 持久化值，变更需兼容存量数据。 */
@Keep
enum class AiFilter(val wire: Int) {
    ALL(0),
    HUMAN_ONLY(1),
    AI_ONLY(2);

    companion object {
        fun fromWire(wire: Int): AiFilter = entries.firstOrNull { it.wire == wire } ?: ALL
    }
}

/** [wire] 为持久化值；服务端无该参数，由客户端按 x_restrict 过滤。 */
@Keep
enum class R18Filter(val wire: Int) {
    ALL(0),
    SAFE_ONLY(1),
    R18_ONLY(2);

    companion object {
        fun fromWire(wire: Int): R18Filter = entries.firstOrNull { it.wire == wire } ?: ALL
    }
}

data class BodyRange(
    val textMin: Int?,
    val textMax: Int?,
    val wordMin: Int?,
    val wordMax: Int?,
    val readMin: Int?,
    val readMax: Int?,
)

data class ResRange(
    val widthMin: Int?,
    val widthMax: Int?,
    val heightMin: Int?,
    val heightMax: Int?,
)

fun bodyRange(f: SearchFilters): BodyRange = when (f.bodyLengthUnit) {
    0 -> BodyRange(f.bodyLengthMin, f.bodyLengthMax, null, null, null, null)
    1 -> BodyRange(null, null, f.bodyLengthMin, f.bodyLengthMax, null, null)
    2 -> BodyRange(null, null, null, null, f.bodyLengthMin, f.bodyLengthMax)
    else -> BodyRange(null, null, null, null, null, null)
}

fun resolutionRange(bucket: String?): ResRange? = when (bucket) {
    "Above3000" -> ResRange(3000, null, 3000, null)
    "Between1000And2999" -> ResRange(1000, 2999, 1000, 2999)
    "Below1000" -> ResRange(null, 999, null, 999)
    else -> null
}

fun contentTypeQuery(value: String?): String? = when (value) {
    null, "illust_and_manga_and_ugoira" -> null
    else -> value
}

fun r18Accept(xRestrict: Int?, mode: R18Filter): Boolean = when (mode) {
    R18Filter.SAFE_ONLY -> (xRestrict ?: 0) <= 0
    R18Filter.R18_ONLY -> (xRestrict ?: 0) > 0
    else -> true
}
