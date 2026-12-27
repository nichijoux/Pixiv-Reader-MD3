package com.pixiv.reader.core.ui.component.input

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent

/**
 * 通用二级轻量化筛选胶囊（32dp 高度，与 [PillSelectButton] 视觉对齐）：
 * 用于在一级 [PillSegmentedRow] 下方承载次级筛选（收藏公开/私密、用户系列类型、COMIC 榜单与分类等），
 * 避免两层全宽分段叠放造成的层级割裂。点缀色统一经 [resolveAccent] 适配单色与彩色风格。
 */
@Composable
fun CompactFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Color = SettingAccentBlue,
    role: Role = Role.RadioButton,
    reselectAllowed: Boolean = false,
) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    val colorScheme = MaterialTheme.colorScheme
    val resolvedAccent = resolveAccent(accent)
    val dark = colorScheme.surface.luminance() < 0.5f
    val pillAlpha = if (dark) 0.18f else 0.12f

    SelectionFeedback { feedback ->
        Surface(
            onClick = {
                if (!selected || reselectAllowed) {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onClick()
                }
            },
            interactionSource = interaction,
            shape = AppShapes.pill,
            color = if (selected) resolvedAccent.copy(alpha = pillAlpha) else colorScheme.surfaceContainerLow,
            border = BorderStroke(
                width = 0.5.dp,
                color = if (selected) {
                    resolvedAccent.copy(alpha = if (dark) 0.48f else 0.36f)
                } else {
                    colorScheme.outlineVariant.copy(alpha = 0.45f)
                },
            ),
            modifier = modifier
                .height(Sizes.s32)
                .then(feedback)
                .semantics {
                    this.role = role
                    this.selected = selected
                }
                .pressScale(interaction),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) resolvedAccent else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Sizes.s16),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) resolvedAccent else colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
