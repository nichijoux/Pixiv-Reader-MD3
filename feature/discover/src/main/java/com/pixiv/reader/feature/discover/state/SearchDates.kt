package com.pixiv.reader.feature.discover.state

import java.time.LocalDate

internal fun durationRange(bucket: String?, today: LocalDate = LocalDate.now()): Pair<String?, String?>? =
    when (bucket) {
        "Last24Hours" -> today.minusDays(1).toString() to today.toString()
        "LastWeek" -> today.minusWeeks(1).toString() to today.toString()
        "LastMonth" -> today.minusMonths(1).toString() to today.toString()
        "LastHalfYear" -> today.minusMonths(6).toString() to today.toString()
        "LastYear" -> today.minusYears(1).toString() to today.toString()
        else -> null
    }
