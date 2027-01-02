package com.pixiv.reader.core.ui.component.input

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent

/**
 * 顶栏/工具栏通用药丸 Select 下拉触发器（下载筛选、作品流切换、收藏标签筛选共用）：
 * 统一胶囊容器、细描边、按压缩放、旋转指示箭头与高圆角 DropdownMenu。
 */
@Composable
fun PillSelectButton(
    label: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    active: Boolean = false,
    accent: Color = SettingAccentBlue,
    maxLabelWidth: Dp = 136.dp,
    contentDescription: String? = null,
    menuContent: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    val colorScheme = MaterialTheme.colorScheme
    val resolvedAccent = resolveAccent(accent)
    val dark = colorScheme.surface.luminance() < 0.5f
    val pillAlpha = if (dark) 0.18f else 0.12f

    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "pillSelectArrow",
    )

    Box(modifier = modifier) {
        Surface(
            onClick = {
                haptic(PixivHaptics.HapticCue.SELECT)
                onExpandedChange(true)
            },
            interactionSource = interaction,
            shape = AppShapes.pill,
            color = if (active) resolvedAccent.copy(alpha = pillAlpha) else colorScheme.surfaceContainerHigh,
            border = BorderStroke(
                width = 0.5.dp,
                color = if (active) {
                    resolvedAccent.copy(alpha = if (dark) 0.48f else 0.36f)
                } else {
                    colorScheme.outlineVariant.copy(alpha = 0.45f)
                },
            ),
            modifier = Modifier.pressScale(interaction),
        ) {
            Row(
                modifier = Modifier.padding(
                    start = if (leadingIcon != null) Spacing.smPlus else Spacing.md,
                    end = Spacing.sm,
                    top = Spacing.xsPlus,
                    bottom = Spacing.xsPlus,
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = if (active) resolvedAccent else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Sizes.s18),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) resolvedAccent else colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = maxLabelWidth),
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = contentDescription,
                    tint = if (active) resolvedAccent else colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(Sizes.s18)
                        .graphicsLayer { rotationZ = arrowRotation },
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            shape = AppShapes.large,
            containerColor = colorScheme.surfaceContainerHigh,
        ) {
            menuContent { onExpandedChange(false) }
        }
    }
}

@Composable
fun PillSelectSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
    )
}

@Composable
fun PillSelectMenuItem(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: ImageVector? = null,
    accent: Color = SettingAccentBlue,
) {
    val haptic = rememberHapticCue()
    SelectableMenuItem(text, selected, leadingIcon, resolveAccent(accent), singleLine = true) {
        haptic(PixivHaptics.HapticCue.SELECT)
        onClick()
    }
}

@Composable
fun SelectableMenuItem(
    text: String,
    selected: Boolean,
    leadingIcon: ImageVector? = null,
    selectedColor: Color = MaterialTheme.colorScheme.primary,
    singleLine: Boolean = false,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    DropdownMenuItem(
        modifier = Modifier.semantics { this.selected = selected },
        leadingIcon = leadingIcon?.let { icon ->
            {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) selectedColor else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(Sizes.s18),
                )
            }
        },
        text = {
            Text(
                text = text,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) selectedColor else colorScheme.onSurface,
                maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                overflow = if (singleLine) TextOverflow.Ellipsis else TextOverflow.Clip,
            )
        },
        trailingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = selectedColor,
                    modifier = Modifier.size(Sizes.s18),
                )
            }
        } else {
            null
        },
        onClick = onClick,
    )
}
