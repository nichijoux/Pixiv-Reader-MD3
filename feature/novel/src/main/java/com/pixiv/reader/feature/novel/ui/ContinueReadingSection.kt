package com.pixiv.reader.feature.novel.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.ui.component.card.SeriesBookCover
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.feature.novel.R

private val CardWidth = 236.dp
private val CoverWidth = 45.dp
private val CoverHeight = 60.dp
private val ProgressBarHeight = 4.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ContinueReadingSection(
    entries: List<ReadingProgressEntity>,
    onOpenReader: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 保留退场动画期间的最后一帧内容，避免清空缓存时高度瞬间塌陷
    var displayEntries by remember { mutableStateOf(entries) }
    if (entries.isNotEmpty()) {
        displayEntries = entries
    }
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = entries.isNotEmpty(),
        enter = fadeIn(motion.defaultEffectsSpec()) + expandVertically(motion.defaultSpatialSpec()),
        exit = fadeOut(motion.fastEffectsSpec()) + shrinkVertically(motion.fastSpatialSpec()),
        modifier = modifier.fillMaxWidth().heroReturnChrome(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SectionTitle(
                text = stringResource(R.string.novel_continue_reading),
                icon = Icons.AutoMirrored.Filled.MenuBook,
                accent = SettingAccentTeal,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.md, end = Spacing.lg, top = Spacing.smPlus),
            )
            LazyRow(
                contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.smPlus),
                horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
            ) {
                items(displayEntries, key = { it.novelId }) { entry ->
                    ContinueReadingCard(
                        entry = entry,
                        onClick = { onOpenReader(entry.novelId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingCard(
    entry: ReadingProgressEntity,
    onClick: () -> Unit,
) {
    val accent = resolveAccent(SettingAccentTeal)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val badgeAlpha = if (dark) 0.18f else 0.12f
    val progress = entry.percentage.coerceIn(0, 100)
    val title = entry.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.novel_resume_untitled)
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .width(CardWidth)
            .pressScale(interaction)
            .clip(AppShapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(Spacing.smPlus),
        horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = CoverWidth, height = CoverHeight)
                .clip(AppShapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            if (!entry.coverUrl.isNullOrBlank()) {
                PixivImage(
                    url = entry.coverUrl,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                SeriesBookCover(
                    modifier = Modifier.fillMaxSize(),
                    iconSize = Sizes.s22,
                    shape = AppShapes.small,
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .height(CoverHeight),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (entry.chapterOrder > 0) {
                        stringResource(R.string.novel_resume_chapter_label, entry.chapterOrder)
                    } else {
                        stringResource(R.string.novel_resume_reading_label)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    modifier = Modifier
                        .padding(start = Spacing.xs)
                        .clip(AppShapes.pill)
                        .background(accent.copy(alpha = badgeAlpha))
                        .padding(horizontal = Spacing.xsPlus, vertical = Spacing.xxs),
                ) {
                    Text(
                        text = "$progress%",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ProgressBarHeight)
                    .clip(AppShapes.pill)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                if (progress > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress / 100f)
                            .fillMaxHeight()
                            .clip(AppShapes.pill)
                            .background(accent),
                    )
                }
            }
        }
    }
}
