package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.novel.R

@Composable
internal fun ContinueReadingSection(entries: List<ReadingProgressEntity>, onOpenReader: (Long) -> Unit) {
    if (entries.isEmpty()) return
    SectionTitle(
        text = stringResource(R.string.novel_continue_reading),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(start = Spacing.md, top = Spacing.sm),
    )
    LazyRow(
        contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        items(entries, key = { it.novelId }) { entry ->
            val progress = entry.percentage.coerceIn(0, 100)
            Card(onClick = { onOpenReader(entry.novelId) }, modifier = Modifier.width(200.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Text(
                        text = entry.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.novel_resume_untitled),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (entry.chapterOrder > 0) {
                            stringResource(R.string.novel_resume_chapter, entry.chapterOrder, progress)
                        } else {
                            stringResource(R.string.novel_resume_progress, progress)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
