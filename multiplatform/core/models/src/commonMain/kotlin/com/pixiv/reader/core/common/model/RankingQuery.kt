package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.config.NovelLanguageFilter
import kotlin.time.Instant

enum class RankingBoard(val modes: List<String>) {
    ILLUST(listOf("day", "week", "month", "day_male", "day_female", "week_rookie", "day_r18")),
    MANGA(listOf("day_manga", "week", "month", "week_rookie", "day_r18")),
    NOVEL(listOf("day", "week", "day_male", "day_female", "week_rookie", "day_r18")),
    AI(listOf("day_ai")),
    ERA(listOf("day", "week", "month")),
    WALLPAPER(ERA.modes),
    USERS(listOf(""));

    fun request(mode: String = "", date: String? = null) =
        RankingQuery(this, mode.ifEmpty { modes.first() }, date?.takeIf { it.isNotEmpty() })

    fun acceptsSize(width: Int, height: Int) = this != WALLPAPER || width >= 1920 && width > height
}

// 语言是客户端投影，原榜和原始名次只按榜种、模式与 UTC 日期驻留。
data class RankingQuery(val board: RankingBoard, val mode: String, val date: String?) {
    init {
        require(mode in board.modes && (board != RankingBoard.USERS || date == null))
        require(validRankingDate(date))
    }

    fun displayKey(language: NovelLanguageFilter) =
        this to if (board == RankingBoard.NOVEL) language else NovelLanguageFilter.ALL
}

fun validRankingDate(date: String?): Boolean = date == null || date.length == 10 &&
    runCatching { Instant.parse("${date}T00:00:00Z") }.isSuccess
