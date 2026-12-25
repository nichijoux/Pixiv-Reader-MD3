package com.pixiv.reader.feature.manga

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.GifBox
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.appTourTarget
import com.pixiv.reader.core.ui.component.input.PillSelectButton
import com.pixiv.reader.core.ui.component.input.PillSelectMenuItem
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.svenjacobs.reveal.RevealShape
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

typealias MangaContentType = com.pixiv.reader.core.common.config.MangaContentType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaTopBar(
    tab: MangaContentType,
    onSelect: (MangaContentType) -> Unit,
    onOpenWatchlist: () -> Unit,
    onOpenMangaRanking: () -> Unit,
    onOpenIllustRanking: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        modifier = modifier,
        title = {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(Modifier.widthIn(max = MAX_CONTENT_WIDTH_DP.dp)) {
                    var menuExpanded by remember { mutableStateOf(false) }
                    PillSelectButton(
                        label = tab.label(),
                        leadingIcon = tab.icon(),
                        expanded = menuExpanded,
                        onExpandedChange = { menuExpanded = it },
                        modifier = Modifier.appTourTarget(
                            target = AppTourTarget.MANGA_TYPE_SWITCHER,
                            shape = RevealShape.RoundRect(20.dp),
                            padding = PaddingValues(4.dp),
                        ),
                        accent = SettingAccentViolet,
                        contentDescription = stringResource(Res.string.manga_cd_switch_type),
                    ) { dismiss ->
                        // 菜单固定按「插画 / 漫画 / 动图」展示（与默认选中的内容类型无关）
                        MENU_ORDER.forEach { type ->
                            PillSelectMenuItem(
                                text = type.label(),
                                leadingIcon = type.icon(),
                                selected = tab == type,
                                accent = SettingAccentViolet,
                                onClick = {
                                    onSelect(type)
                                    dismiss()
                                },
                            )
                        }
                    }
                }
            }
        },
        actions = {
            // 顶部奖杯入口跳对应榜单（动图段无榜单页）
            when (tab) {
                MangaContentType.MANGA -> Row(
                    modifier = Modifier.appTourTarget(
                        target = AppTourTarget.MANGA_RANKING,
                        shape = RevealShape.RoundRect(16.dp),
                        padding = PaddingValues(4.dp),
                    ),
                ) {
                    IconButton(onClick = onOpenWatchlist) {
                        Icon(
                            Icons.Filled.NotificationsActive,
                            contentDescription = stringResource(Res.string.manga_cd_watchlist),
                        )
                    }
                    IconButton(onClick = onOpenMangaRanking) {
                        Icon(
                            Icons.Filled.Leaderboard,
                            contentDescription = stringResource(Res.string.manga_ranking_title),
                        )
                    }
                }
                MangaContentType.ILLUST -> IconButton(
                    onClick = onOpenIllustRanking,
                    modifier = Modifier.appTourTarget(
                        target = AppTourTarget.MANGA_RANKING,
                        shape = RevealShape.Circle,
                        padding = PaddingValues(4.dp),
                    ),
                ) {
                    Icon(
                        Icons.Filled.Leaderboard,
                        contentDescription = stringResource(Res.string.illust_ranking_title),
                    )
                }
                MangaContentType.UGOIRA -> Unit
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    )
}

/**
 * 菜单展示顺序与枚举声明顺序排耦：改菜单顺序不影响 `MangaContentType` 的既有语义。
 */
private val MENU_ORDER = listOf(
    MangaContentType.ILLUST,
    MangaContentType.MANGA,
    MangaContentType.UGOIRA,
)

@Composable
private fun MangaContentType.label(): String = stringResource(when (this) {
    MangaContentType.MANGA -> Res.string.manga_content_manga
    MangaContentType.ILLUST -> Res.string.manga_content_illust
    MangaContentType.UGOIRA -> Res.string.manga_content_ugoira
})

private fun MangaContentType.icon(): ImageVector = when (this) {
    MangaContentType.MANGA -> Icons.Filled.Collections
    MangaContentType.ILLUST -> Icons.Filled.Image
    MangaContentType.UGOIRA -> Icons.Filled.GifBox
}
