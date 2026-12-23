package com.pixiv.reader.core.ui.component.input

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.shared.design.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

private const val DialogWidthFraction = 0.88f

enum class ConfirmDialogVariant(
    val defaultIcon: ImageVector,
) {
    DANGER(Icons.Filled.DeleteOutline),
    WARNING(Icons.Filled.Info),
    NEUTRAL(Icons.Filled.Info),
}

/**
 * 通用弹窗容器（确认/信息/输入共用）：同时传入 [bodyContent] 与 [message] 时优先展示 [bodyContent]。
 * 窗口按 88% 屏宽（280~[maxWidth]）紧贴包裹 Surface，保证四边点遮罩自然关闭且自带键盘避让。
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String? = null,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ConfirmDialogVariant = ConfirmDialogVariant.DANGER,
    icon: ImageVector? = null,
    accent: Color = Color.Unspecified,
    dismissText: String? = null,
    showDismissButton: Boolean = true,
    confirmEnabled: Boolean = true,
    maxWidth: Dp = 380.dp,
    leadingAction: (@Composable () -> Unit)? = null,
    reserveActionSpace: Boolean = false,
    bodyContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val dark = colorScheme.surface.luminance() < 0.5f
    val badgeAlpha = if (dark) 0.18f else 0.12f
    val isDanger = variant == ConfirmDialogVariant.DANGER
    val resolvedAccent = when {
        isDanger -> colorScheme.error
        accent != Color.Unspecified -> resolveAccent(accent)
        else -> colorScheme.primary
    }
    val confirmContainerColor = if (isDanger) colorScheme.error else colorScheme.primary
    val confirmContentColor = if (isDanger) colorScheme.onError else colorScheme.onPrimary
    val resolvedIcon = icon ?: variant.defaultIcon
    val haptic = rememberHapticCue()
    val confirmInteraction = remember { MutableInteractionSource() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = modifier
                // 先限制可用空间，避免 fillMaxWidth 把大窗口的宽度锁死在 88%。
                .widthIn(min = 280.dp, max = maxWidth / DialogWidthFraction)
                .fillMaxWidth(DialogWidthFraction)
                .imePadding(),
            shape = MaterialTheme.shapes.extraLarge,
            color = colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
            border = BorderStroke(0.5.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing.lgPlus),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    if (isDanger) {
                        Box(
                            modifier = Modifier
                                .size(Sizes.s40)
                                .background(
                                    resolvedAccent.copy(alpha = badgeAlpha),
                                    RoundedCornerShape(12.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = resolvedIcon,
                                contentDescription = null,
                                tint = resolvedAccent,
                                modifier = Modifier.size(Sizes.s20),
                            )
                        }
                    } else {
                        AccentIconBadge(
                            icon = resolvedIcon,
                            accent = if (accent != Color.Unspecified) accent else colorScheme.primary,
                            size = Sizes.s40,
                            cornerRadius = 12.dp,
                            iconSize = Sizes.s20,
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (bodyContent != null) {
                    Column(
                        modifier = Modifier
                            .then(if (reserveActionSpace) Modifier.weight(1f, fill = false) else Modifier)
                            .fillMaxWidth()
                            .padding(top = Spacing.md),
                        content = bodyContent,
                    )
                } else if (message != null) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = Spacing.md),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.lgPlus),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (leadingAction != null) {
                        leadingAction()
                    }
                    Spacer(Modifier.weight(1f))
                    if (showDismissButton) {
                        TextButton(
                            onClick = onDismiss,
                            shape = AppShapes.pill,
                            contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
                        ) {
                            Text(
                                text = dismissText ?: stringResource(Res.string.common_cancel),
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(Spacing.xs))
                    }
                    Button(
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onConfirm()
                        },
                        enabled = confirmEnabled,
                        interactionSource = confirmInteraction,
                        shape = AppShapes.pill,
                        contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = confirmContainerColor,
                            contentColor = confirmContentColor,
                        ),
                        modifier = Modifier.pressScale(confirmInteraction),
                    ) {
                        Text(text = confirmText, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
