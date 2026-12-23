package com.pixiv.reader.feature.novel.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.database.entity.ReadingProgressEntity

@Composable
internal fun ContinueReadingSection(
    entries: List<ReadingProgressEntity>,
    onOpenReader: (ReadingProgressEntity) -> Unit,
    onRemoveEntry: (ReadingProgressEntity) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ContinueReadingLayout(
        entries = remember(entries) {
            entries.map { item ->
                ResumeCard(item, item.novelId, item.sourceKey, item.title, item.coverUrl, item.percentage,
                    item.chapterOrder, item.sourceKey.substringBefore(':'), item.sourceKey.substringAfter(':'))
            }
        },
        onOpenReader = onOpenReader,
        onRemoveEntry = onRemoveEntry,
        onClearAll = onClearAll,
        modifier = modifier,
    )
}
