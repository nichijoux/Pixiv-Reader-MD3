package com.pixiv.reader.feature.discover.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.FeedPager
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.feature.discover.state.labelRes
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun SearchResultHeader(
    pager: PagerState,
    onTab: (SearchType) -> Unit,
    supportsSelection: Boolean,
    selectionMode: Boolean,
    hasVisible: Boolean,
    onSelect: () -> Unit,
    isSavedSearch: Boolean,
    canSave: Boolean,
    onSave: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        PillSegmentedRow(
            options = SEARCH_TYPE_OPTIONS,
            selected = SearchType.entries[pager.currentPage],
            pagerState = pager,
            onSelect = onTab,
            modifier = Modifier.weight(1f),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
        ) {
            AnimatedVisibility(
                visible = supportsSelection,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
            ) {
                SearchHeaderIconButton(
                    icon = Icons.Filled.Checklist,
                    contentDescription = stringResource(Res.string.select_mode_cd),
                    active = selectionMode,
                    enabled = hasVisible,
                    onClick = onSelect,
                )
            }
            SearchHeaderIconButton(
                icon = if (isSavedSearch) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                contentDescription = stringResource(
                    if (isSavedSearch) Res.string.search_remove_saved else Res.string.search_save,
                ),
                active = isSavedSearch,
                enabled = canSave,
                onClick = onSave,
            )
        }
    }
}

@Composable
fun ColumnScope.SearchResultPages(
    state: PagerState,
    selecting: Boolean,
    showPopularPreview: Boolean,
    onSwitchToLatest: () -> Unit,
    header: @Composable (select: (SearchType) -> Unit) -> Unit,
    selectionBar: @Composable () -> Unit,
    filters: @Composable () -> Unit,
    content: @Composable (SearchType, Boolean) -> Unit,
) {
    FeedPager(state, userScrollEnabled = !selecting, header = { select ->
        Column(
            Modifier.fillMaxWidth().heroReturnChrome().background(MaterialTheme.colorScheme.surface),
        ) {
            AnimatedContent(
                targetState = selecting,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "searchHeaderMode",
            ) { active ->
                if (active) selectionBar() else header { select(it.ordinal) }
            }
            if (!selecting) filters()
            AnimatedVisibility(
                visible = !selecting && showPopularPreview,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                PopularPreviewStrip(onSwitchToLatest = onSwitchToLatest)
            }
        }
    }) { page, current -> content(SearchType.entries[page], current) }
}

private val SEARCH_TYPE_OPTIONS = SearchType.entries.map { it to it.labelRes }

@Composable
private fun SearchHeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    accent: Color = SettingAccentBlue,
) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    val colorScheme = MaterialTheme.colorScheme
    val dark = colorScheme.surface.luminance() < 0.5f
    val resolvedAccent = resolveAccent(accent)
    val baseContainer = if (dark) colorScheme.surfaceContainerLow else colorScheme.surfaceContainerHigh
    val containerColor = if (active) {
        resolvedAccent.copy(alpha = if (dark) 0.22f else 0.14f)
    } else {
        baseContainer
    }
    val contentColor = when {
        !enabled -> colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        active -> resolvedAccent
        else -> colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = {
            haptic(PixivHaptics.HapticCue.SELECT)
            onClick()
        },
        enabled = enabled,
        interactionSource = interaction,
        shape = AppShapes.circle,
        color = containerColor,
        modifier = Modifier
            .size(Sizes.s40)
            .semantics {
                this.role = Role.Button
                this.selected = active
                this.contentDescription = contentDescription
            }
            .pressScale(interaction),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(Sizes.s20),
            )
        }
    }
}

@Composable
fun PopularPreviewStrip(
    onSwitchToLatest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = rememberHapticCue()
    val colorScheme = MaterialTheme.colorScheme
    val dark = colorScheme.surface.luminance() < 0.5f
    val accent = resolveAccent(SettingAccentOrange)
    val actionInteraction = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        shape = AppShapes.card,
        color = accent.copy(alpha = if (dark) 0.14f else 0.08f),
        border = BorderStroke(0.5.dp, accent.copy(alpha = if (dark) 0.32f else 0.22f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = Spacing.md,
                    end = Spacing.xsPlus,
                    top = Spacing.xsPlus,
                    bottom = Spacing.xsPlus,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Icon(
                imageVector = Icons.Filled.Whatshot,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(Sizes.s16),
            )
            Text(
                text = stringResource(Res.string.search_popular_preview_banner),
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Surface(
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onSwitchToLatest()
                },
                interactionSource = actionInteraction,
                shape = AppShapes.pill,
                color = accent.copy(alpha = if (dark) 0.22f else 0.14f),
                modifier = Modifier.pressScale(actionInteraction),
            ) {
                Text(
                    text = stringResource(Res.string.search_switch_latest),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = Spacing.smPlus, vertical = Spacing.xsPlus),
                )
            }
        }
    }
}
