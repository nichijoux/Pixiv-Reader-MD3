package com.pixiv.reader.feature.discover.state

import java.time.LocalDate

internal fun resolveSearchPlan(
    rawWord: String,
    type: SearchType,
    filters: SearchFilters,
    isPremium: Boolean,
    today: LocalDate = LocalDate.now(),
): SearchPlan = buildSearchPlan(rawWord, type, filters, isPremium) { durationRange(it, today) }
