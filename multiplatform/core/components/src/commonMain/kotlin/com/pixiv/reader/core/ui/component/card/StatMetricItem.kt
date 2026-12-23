package com.pixiv.reader.core.ui.component.card

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing

/**
 * 统一紧凑两排统计指标项（插画详情 / 小说详情 / 用户主页共用）：
 * 上排 `[淡底圆角图标徽标 + 数值]`、下排 `[标签]`，兼顾空间利用率与信息层次；
 * 点缀色经 [AccentIconBadge] 统一走 `resolveAccent`，单色/彩色风格与亮暗模式自动适配。
 */
@Composable
fun StatMetricItem(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    accent: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
) {
    val resolvedAccent = if (accent == Color.Unspecified) MaterialTheme.colorScheme.primary else accent
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(AppShapes.card)
                        .clickable(onClick = onClick)
                        .padding(horizontal = Spacing.xs, vertical = Spacing.sm)
                } else {
                    Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs)
                },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            AccentIconBadge(
                icon = icon,
                accent = resolvedAccent,
                size = 22.dp,
                cornerRadius = 7.dp,
                iconSize = 14.dp,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = Spacing.xs),
        )
    }
}
