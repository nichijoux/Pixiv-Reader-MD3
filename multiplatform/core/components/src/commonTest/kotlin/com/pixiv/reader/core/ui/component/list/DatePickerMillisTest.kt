package com.pixiv.reader.core.ui.component.list

import com.pixiv.reader.core.common.model.RankingBoard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DatePickerMillisTest {
    @Test fun utcMidnightSurvivesRankingSelectionAndLeapDays() {
        for ((date, millis) in listOf("1970-01-01" to 0L, "2024-02-29" to 1709164800000L)) {
            assertEquals(millis, parseDatePickerMillis(date))
            assertEquals(date, RankingBoard.ERA.request("week", formatDatePickerMillis(millis)).date)
        }
        assertNull(parseDatePickerMillis("2025-02-29"))
    }
}
