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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.card.SeriesBookCover
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.shared.design.ArtworkImage as PixivImage
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.feature.novel.state.ReadingShelf
import com.pixiv.reader.shared.ReadingPlace
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

private val CardWidth = 236.dp
private val CoverWidth = 45.dp
private val CoverHeight = 60.dp
private val ProgressBarHeight = 4.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ContinueReadingLayout(
    shelf: ReadingShelf,
    entries: List<ReadingPlace>,
    onOpenReader: (ReadingPlace) -> Unit,
    modifier: Modifier = Modifier,
    clearConfirmation: String? = null,
    localLabels: (ReadingPlace) -> Pair<String, String> = { entry ->
        entry.sourceKey.substringBefore(':') to entry.sourceKey.substringAfter(':')
    },
) {
    var confirm by remember(shelf) { mutableStateOf(false) }
    if (confirm && clearConfirmation != null) ConfirmDialog(
        title = stringResource(Res.string.novel_clear_online_progress),
        message = clearConfirmation,
        confirmText = stringResource(Res.string.common_confirm),
        onDismiss = { confirm = false },
        onConfirm = {
            confirm = false
            shelf.clearOnline()
        },
    )
    // 保留退场动画期间的最后一帧内容，避免清空缓存时高度瞬间塌陷
    var displayEntries by remember(shelf) { mutableStateOf(entries) }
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Spacing.md, end = Spacing.sm, top = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionTitle(
                    text = stringResource(Res.string.novel_continue_reading),
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    accent = SettingAccentTeal,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (displayEntries.any { it.sourceKey.isEmpty() }) TextButton(
                    onClick = { if (clearConfirmation == null) shelf.clearOnline() else confirm = true },
                    shape = AppShapes.pill,
                    contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = 0.dp),
                    modifier = Modifier.padding(bottom = Spacing.xsPlus),
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = stringResource(Res.string.novel_clear_online_progress),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = Spacing.xxs),
                    )
                }
            }
            LazyRow(
                contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.smPlus),
                horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
            ) {
                items(displayEntries, key = { "${it.novelId}:${it.sourceKey}" }) { entry ->
                    ContinueReadingCard(
                        entry = entry,
                        localLabels = localLabels,
                        onClick = { onOpenReader(entry) },
                        onRemove = { shelf.remove(entry) },
                        modifier = animateFeedItem(Modifier, motion),
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingCard(
    entry: ReadingPlace,
    localLabels: (ReadingPlace) -> Pair<String, String>,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = resolveAccent(SettingAccentTeal)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val badgeAlpha = if (dark) 0.18f else 0.12f
    val progress = entry.percentage.coerceIn(0, 100)
    val title = entry.title.takeIf { it.isNotBlank() } ?: stringResource(Res.string.novel_resume_untitled)
    val interaction = remember { MutableInteractionSource() }
    val haptic = rememberHapticCue()

    Row(
        modifier = modifier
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(Res.string.novel_continue_reading_remove_cd),
                            onClick = {
                                haptic(PixivHaptics.HapticCue.SELECT)
                                onRemove()
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(Res.string.novel_continue_reading_remove_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when {
                        entry.sourceKey.isNotEmpty() -> {
                            val (extension, scope) = localLabels(entry)
                            val format = if (extension == "MARKDOWN") "MD" else extension
                            val label = when {
                                scope == "series" -> Res.string.novel_resume_local_series
                                scope.startsWith("partial") -> Res.string.novel_resume_local_partial
                                else -> Res.string.novel_resume_local
                            }
                            stringResource(label, format)
                        }
                        entry.chapterOrder > 0 -> stringResource(Res.string.novel_resume_online_chapter, entry.chapterOrder)
                        else -> stringResource(Res.string.novel_resume_online)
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
