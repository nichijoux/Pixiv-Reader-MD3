package com.pixiv.reader.core.ui.component.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.card.TagChip
import com.pixiv.reader.core.ui.theme.Spacing

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailTags(
    workId: Long,
    allTags: List<String>,
    collapse: String,
    onSearchTag: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var tagsExpanded by rememberSaveable(workId) { mutableStateOf(false) }
    val maxCollapsedTags = 8
    val visibleTags = if (tagsExpanded || allTags.size <= maxCollapsedTags) {
        allTags
    } else {
        allTags.take(maxCollapsedTags)
    }
    if (allTags.isNotEmpty()) {
        FlowRow(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
            verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
        ) {
            visibleTags.forEach { tagName ->
                TagChip(
                    text = "#$tagName",
                    onClick = { onSearchTag(tagName) },
                )
            }
            if (allTags.size > maxCollapsedTags) {
                TagChip(
                    text = if (tagsExpanded) {
                        collapse
                    } else {
                        stringResource(R.string.detail_tags_more, allTags.size - maxCollapsedTags)
                    },
                    onClick = { tagsExpanded = !tagsExpanded },
                )
            }
        }
    }
}
