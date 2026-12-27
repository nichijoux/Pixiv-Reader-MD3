package com.pixiv.reader.feature.user.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.SettingsCardItem
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

/** 分组卡采用 MD3 tonal `surfaceContainer` 与大圆角，组内纯留白分隔。 */
@Composable
fun MeGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(content = content)
    }
}

@Composable
private fun MeRowIcon(icon: ImageVector, accent: Color) {
    AccentIconBadge(icon = icon, accent = accent)
}

/**
 * [onClick] 非空时整行可点，点击带按压缩放 + SELECT 轻触觉（触觉语义全 App 统一）。
 * [accent] 传 [Color.Unspecified] 由本组件回退主题 primary，彩色风格关闭时再由 `resolveAccent` 统一。
 */
@Composable
fun MeRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleMaxLines: Int = 2,
    accent: Color = Color.Unspecified,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val iconAccent = if (accent == Color.Unspecified) MaterialTheme.colorScheme.primary else accent
    // 触觉回调在组合期无条件获取（避免在条件分支里调用 @Composable）
    val haptic = rememberHapticCue()
    // 行手势与按压缩放共享同一 interactionSource，否则收不到 pressed 态
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(
                if (onClick != null) {
                    Modifier
                        .pressScale(interactionSource = interactionSource)
                        .clip(AppShapes.card)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = LocalIndication.current,
                            onClick = {
                                haptic(PixivHaptics.HapticCue.SELECT)
                                onClick()
                            },
                        )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = Spacing.lg, vertical = Spacing.mdPlus),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MeRowIcon(icon = icon, accent = iconAccent)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = Spacing.lg),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = subtitleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = Spacing.xxs),
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
internal fun MeValueTrailing(value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Spacing.xxs),
        )
    }
}

@Composable
fun MeArrowTrailing(
    icon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun MeItemGroup(items: List<SettingsCardItem>) {
    MeGroupCard {
        items.forEach { item ->
            MeRow(
                icon = item.icon,
                title = item.title,
                subtitle = item.description.takeIf { it.isNotBlank() },
                accent = item.accent,
                trailing = { MeArrowTrailing(item.trailingIcon) },
                onClick = item.onClick,
            )
        }
    }
}

@Composable
internal fun MeQuickGrid(
    items: List<SettingsCardItem>,
    columns: Int = 2,
    modifier: Modifier = Modifier,
) {
    val safeColumns = columns.coerceAtLeast(1)
    val rows = items.chunked(safeColumns)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        rows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                rowItems.forEach { item ->
                    MeQuickTile(
                        item = item,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(safeColumns - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MeQuickTile(
    item: SettingsCardItem,
    modifier: Modifier = Modifier,
) {
    val haptic = rememberHapticCue()
    val interactionSource = remember { MutableInteractionSource() }
    val iconAccent = if (item.accent == Color.Unspecified) MaterialTheme.colorScheme.primary else item.accent
    Surface(
        onClick = {
            haptic(PixivHaptics.HapticCue.SELECT)
            item.onClick()
        },
        interactionSource = interactionSource,
        shape = AppShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.pressScale(interactionSource = interactionSource),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = Spacing.md, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
        ) {
            AccentIconBadge(
                icon = item.icon,
                accent = iconAccent,
                size = Sizes.s36,
                cornerRadius = 10.dp,
                iconSize = Sizes.s18,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.description.isNotBlank()) {
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = Spacing.xxs),
                    )
                }
            }
        }
    }
}

@Composable
fun <T> MeSegmentedRow(
    icon: ImageVector,
    title: String,
    selected: T,
    options: List<Pair<T, UiStringId>>,
    accent: Color = Color.Unspecified,
    subtitle: String? = null,
    onSelect: (T) -> Unit,
) {
    MeRow(icon = icon, title = title, subtitle = subtitle, accent = accent)
    PillSegmentedRow(
        options = options,
        selected = selected,
        onSelect = onSelect,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.md),
    )
}

/**
 * 菜单必须包在行尾值区的 Box 内：DropdownMenu 锚定最近父布局的 top-start，
 * 包在整行 Box 里会从左缘弹出而不是右对齐。
 */
@Composable
internal fun <T> MeDropdownRow(
    icon: ImageVector,
    title: String,
    currentValue: String,
    options: List<Pair<T, UiStringId>>,
    accent: Color = Color.Unspecified,
    subtitle: String? = null,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val haptic = rememberHapticCue()
    MeRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        accent = accent,
        trailing = {
            Box {
                MeValueTrailing(currentValue)
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    // 全 App 浮层统一口径：高圆角 + 抬高一层容器色
                    shape = AppShapes.large,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    options.forEach { (value, labelRes) ->
                        val label = stringResource(labelRes)
                        val isSelected = label == currentValue
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = label,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            },
                            trailingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(Sizes.s18),
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = {
                                haptic(PixivHaptics.HapticCue.SELECT)
                                onSelect(value)
                                expanded = false
                            },
                        )
                    }
                }
            }
        },
        onClick = { expanded = true },
    )
}

internal enum class MeDraftFeedbackKind { INFO, SUCCESS, ERROR }

/** 网络与翻译页共用的二级表单容器（置于 `MeGroupCard` 内形成柔和嵌套层）。 */
@Composable
internal fun MeConfigPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.md),
        shape = AppShapes.card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            content = content,
        )
    }
}

/** 网络与翻译页共用的草稿反馈与底部保存/重置操作区。 */
@Composable
internal fun MeDraftActionBar(
    hasUnsavedChanges: Boolean,
    showReset: Boolean,
    feedback: MeDraftFeedback?,
    onSave: () -> Unit,
    onReset: () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val haptic = rememberHapticCue()
    val saveInteraction = remember { MutableInteractionSource() }
    val resetInteraction = remember { MutableInteractionSource() }

    Column(modifier = Modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = feedback != null || hasUnsavedChanges,
            enter = expandVertically(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            if (feedback != null) {
                val (bgColor, textColor) = when (feedback.kind) {
                    MeDraftFeedbackKind.SUCCESS ->
                        MaterialTheme.extendedColors.success.copy(alpha = 0.12f) to MaterialTheme.colorScheme.onSurface
                    MeDraftFeedbackKind.ERROR ->
                        MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
                    MeDraftFeedbackKind.INFO ->
                        MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurface
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = Spacing.sm),
                    shape = AppShapes.card,
                    color = bgColor,
                ) {
                    Text(
                        text = stringResource(feedback.messageRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = textColor,
                        modifier = Modifier.padding(Spacing.md),
                    )
                }
            } else if (hasUnsavedChanges) {
                Text(
                    text = stringResource(Res.string.network_unsaved_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                )
            }
        }

        Button(
            onClick = {
                haptic(PixivHaptics.HapticCue.SELECT)
                onSave()
            },
            enabled = hasUnsavedChanges,
            interactionSource = saveInteraction,
            shape = AppShapes.pill,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .pressScale(saveInteraction),
        ) {
            Text(stringResource(Res.string.network_save))
        }

        AnimatedVisibility(
            visible = showReset,
            enter = expandVertically(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.xs),
                contentAlignment = Alignment.Center,
            ) {
                TextButton(
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onReset()
                    },
                    interactionSource = resetInteraction,
                    shape = AppShapes.pill,
                    modifier = Modifier.pressScale(resetInteraction),
                ) {
                    Text(stringResource(Res.string.network_reset))
                }
            }
        }
    }
}

/**
 * 触觉分两档：整行点击由 [MeRow] 发 SELECT；拨动开关本体另发 TOGGLE。
 * Switch 自身消费指针事件，不会同时触发整行回调，两档并存不重复轰炸。
 */
@Composable
fun MeSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    accent: Color = Color.Unspecified,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val haptic = rememberHapticCue()
    MeRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        accent = accent,
        trailing = {
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = {
                    haptic(PixivHaptics.HapticCue.TOGGLE)
                    onCheckedChange(it)
                },
            )
        },
        onClick = if (enabled) ({ onCheckedChange(!checked) }) else null,
    )
}
