package com.pixiv.reader.core.ui.component.feedback

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

data class GestureHintItem(
    val icon: ImageVector,
    val text: String,
)

/**
 * 首次进入全屏查看器/小说阅读器等沉浸场景的非阻塞轻提示卡：
 * 不铺设全屏遮罩、不拦截卡外手势，支持按宿主调色板自定义配色。
 */
@Composable
fun GestureHintCard(
    visible: Boolean,
    title: String,
    items: List<GestureHintItem>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    secondaryContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
) {
    val motionScheme = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible && items.isNotEmpty(),
        enter = slideInVertically(motionScheme.fastSpatialSpec()) { it / 2 } +
            fadeIn(motionScheme.fastEffectsSpec()),
        exit = slideOutVertically(motionScheme.fastEffectsSpec()) { it / 2 } +
            fadeOut(motionScheme.fastEffectsSpec()),
        modifier = modifier,
    ) {
        Surface(
            color = containerColor,
            contentColor = contentColor,
            shape = AppShapes.large,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = 6.dp,
            modifier = Modifier
                .padding(horizontal = Spacing.lg)
                .widthIn(max = 360.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(
                    start = Spacing.lg,
                    end = Spacing.md,
                    top = Spacing.md,
                    bottom = Spacing.md,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                    )
                    TextButton(
                        onClick = onDismiss,
                        contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = 0.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.gesture_hint_got_it),
                            style = MaterialTheme.typography.labelLarge,
                            color = accentColor,
                        )
                    }
                }
                items.forEach { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(Sizes.s18),
                        )
                        Text(
                            text = item.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryContentColor,
                        )
                    }
                }
            }
        }
    }
}
