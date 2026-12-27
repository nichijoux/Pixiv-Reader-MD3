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
@OptIn(ExperimentalFoundationApi::class)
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
    val colorSpec = MaterialTheme.motionScheme.fastEffectsSpec<Color>()

    val targetContainer = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.12f)
        isFollowed -> scheme.primaryContainer
        else -> scheme.primary
    }
    val targetContent = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.38f)
        isFollowed -> scheme.onPrimaryContainer
        else -> scheme.onPrimary
    }
    val targetBorder = when {
        !enabled || !isFollowed -> Color.Transparent
        else -> scheme.primary.copy(alpha = 0.45f)
    }

    val containerColor by animateColorAsState(targetContainer, animationSpec = colorSpec, label = "followBg")
    val contentColor by animateColorAsState(targetContent, animationSpec = colorSpec, label = "followFg")
    val borderColor by animateColorAsState(targetBorder, animationSpec = colorSpec, label = "followBorder")

    val horizontalPadding = if (compact) Spacing.md else Spacing.lg
    val verticalPadding = if (compact) 6.dp else 10.dp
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
            text = if (isFollowed) followedText else followText,
            style = textStyle,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
