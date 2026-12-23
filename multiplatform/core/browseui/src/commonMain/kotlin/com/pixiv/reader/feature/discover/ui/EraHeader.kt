package com.pixiv.reader.feature.discover.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.pixiv.reader.core.ranking.ui.RankingDateChipRow
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing

@Composable
fun EraHeader(
    selectedDate: String?,
    eraChips: Boolean,
    onDate: (String?) -> Unit,
) {
    if (eraChips) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            listOf(
                "2010" to "2010-12-31",
                "2015" to "2015-12-31",
                "2020" to "2020-12-31",
                "2024" to "2024-12-31",
            ).forEach { (label, date) ->
                Surface(
                    color = if (selectedDate == date) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    shape = AppShapes.pill,
                    modifier = Modifier.clip(AppShapes.pill).clickable { onDate(date) },
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selectedDate == date) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
                    )
                }
            }
        }
    }
    selectedDate?.let { date ->
        RankingDateChipRow(
            date = date,
            onSelectDate = onDate,
            onClear = { onDate(null) },
        )
    }
}
