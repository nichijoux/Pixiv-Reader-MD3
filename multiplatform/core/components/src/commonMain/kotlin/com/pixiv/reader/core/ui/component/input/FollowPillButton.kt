package com.pixiv.reader.core.ui.component.input

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

/**
 * 统一作者关注胶囊按钮（插画详情 / 小说详情 / 小说系列 / 创作者卡片 / 用户主页共用）：
 * - 未关注：主色实心胶囊（primary / onPrimary），明确主要行动号召
 * - 已关注：柔和主色容器 + 轻描边（primaryContainer / onPrimaryContainer），降低视觉权重
 * - 禁用/请求中：对齐 M3 disabled tonal 透明度（onSurface 12% 底 + 38% 字）
 * 自绘以原生支持 [onLongClick]（用户主页长按私密关注），并自带按压微缩放反馈。
 */
@Composable
fun FollowPillButton(
    isFollowed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    followText: String = stringResource(Res.string.follow),
    followedText: String = stringResource(Res.string.following),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val scheme = MaterialTheme.colorScheme
    ProfileActionPill(
        text = if (isFollowed) followedText else followText,
        container = if (isFollowed) scheme.primaryContainer else scheme.primary,
        content = if (isFollowed) scheme.onPrimaryContainer else scheme.onPrimary,
        border = if (isFollowed) scheme.primary.copy(alpha = 0.45f) else Color.Transparent,
        enabled = enabled, modifier = modifier, compact = compact,
        interactionSource = interactionSource, onLongClick = onLongClick, onClick = onClick,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProfileActionPill(
    text: String,
    container: Color,
    content: Color,
    border: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val scheme = MaterialTheme.colorScheme
    val colorSpec = MaterialTheme.motionScheme.fastEffectsSpec<Color>()
    val containerColor by animateColorAsState(
        if (enabled) container else scheme.onSurface.copy(alpha = 0.12f), colorSpec, label = "profileButtonBackground",
    )
    val contentColor by animateColorAsState(
        if (enabled) content else scheme.onSurface.copy(alpha = 0.38f), colorSpec, label = "profileButtonText",
    )
    val borderColor by animateColorAsState(
        if (enabled) border else Color.Transparent, colorSpec, label = "profileButtonBorder",
    )

    val horizontalPadding = if (compact) Spacing.md else Spacing.lg
    val verticalPadding = if (compact) Spacing.xsPlus else Spacing.smPlus
    val textStyle = (if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge)
        .copy(fontWeight = FontWeight.SemiBold)

    Box(
        modifier = modifier
            .pressScale(interactionSource, pressedScale = 0.96f)
            .clip(AppShapes.pill)
            .background(containerColor)
            .then(
                if (borderColor != Color.Transparent) {
                    Modifier.border(width = 1.dp, color = borderColor, shape = AppShapes.pill)
                } else {
                    Modifier
                },
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = textStyle,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
