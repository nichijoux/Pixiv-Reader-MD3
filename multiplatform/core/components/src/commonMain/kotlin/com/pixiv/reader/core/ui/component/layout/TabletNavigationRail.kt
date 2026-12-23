package com.pixiv.reader.core.ui.component.layout

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.appTourTarget
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.theme.LocalColorStyleEnabled
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.svenjacobs.reveal.RevealShape
import kotlinx.coroutines.launch
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

/** 自适应导航项；[accent] 为 [Color.Unspecified] 或关闭彩色风格时经 [resolveAccent] 回退 primary。 */
data class AdaptiveNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon,
    val accent: Color = Color.Unspecified,
    val tourTarget: AppTourTarget? = null,
)

fun mainNavigationItems(home: String, manga: String, novel: String, follow: String, me: String): List<AdaptiveNavItem> = listOf(
    AdaptiveNavItem(
        "home_tab",
        home,
        Icons.Filled.Home,
        accent = SettingAccentBlue,
        tourTarget = AppTourTarget.TAB_HOME,
    ),
    AdaptiveNavItem(
        "manga_tab",
        manga,
        Icons.Filled.Collections,
        accent = SettingAccentViolet,
        tourTarget = AppTourTarget.TAB_MANGA,
    ),
    AdaptiveNavItem(
        "novel_tab",
        novel,
        Icons.AutoMirrored.Filled.MenuBook,
        accent = SettingAccentTeal,
        tourTarget = AppTourTarget.TAB_NOVEL,
    ),
    AdaptiveNavItem(
        "follow_tab",
        follow,
        Icons.Filled.Favorite,
        accent = SettingAccentPink,
        tourTarget = AppTourTarget.TAB_FOLLOW,
    ),
    AdaptiveNavItem(
        "me_tab",
        me,
        Icons.Filled.Person,
        accent = SettingAccentGreen,
        tourTarget = AppTourTarget.TAB_ME,
    ),
)

@Composable
fun TabletNavigationRail(
    items: List<AdaptiveNavItem>,
    selectedRoute: String?,
    onSelect: (String) -> Unit,
) {
    val haptic = rememberHapticCue()
    val railState = rememberWideNavigationRailState()
    val railScope = rememberCoroutineScope()
    WideNavigationRail(
        state = railState,
        modifier = Modifier.fillMaxHeight(),
        header = {
            IconButton(
                onClick = { railScope.launch { railState.toggle() } },
                modifier = Modifier.appTourTarget(
                    target = AppTourTarget.NAV_RAIL_TOGGLE,
                    shape = RevealShape.Circle,
                    padding = PaddingValues(4.dp),
                ),
            ) {
                Icon(
                    Icons.Filled.Menu,
                    contentDescription = stringResource(Res.string.nav_toggle_rail_cd),
                )
            }
        },
    ) {
        val railExpanded = railState.targetValue == WideNavigationRailValue.Expanded
        val colorStyle = LocalColorStyleEnabled.current
        val scheme = MaterialTheme.colorScheme
        items.forEach { item ->
            val selected = selectedRoute == item.route
            val navColors = if (colorStyle) {
                val railAccent = resolveAccent(
                    if (item.accent == Color.Unspecified) scheme.primary else item.accent,
                )
                railColors(railAccent, railAccent, railAccent.copy(alpha = 0.16f), scheme.onSurfaceVariant)
            } else {
                railColors(scheme.onSecondaryContainer, scheme.onSurface, scheme.secondaryContainer, scheme.onSurfaceVariant)
            }
            val tourModifier = item.tourTarget?.let { target ->
                Modifier.appTourTarget(
                    target = target,
                    shape = RevealShape.RoundRect(16.dp),
                    padding = PaddingValues(4.dp),
                )
            } ?: Modifier
            WideNavigationRailItem(
                modifier = tourModifier,
                selected = selected,
                onClick = {
                    if (!selected) {
                        haptic(PixivHaptics.HapticCue.SELECT)
                    }
                    onSelect(item.route)
                },
                icon = {
                    Icon(
                        imageVector = if (selected) item.selectedIcon else item.icon,
                        contentDescription = item.label,
                    )
                },
                label = { Text(item.label) },
                railExpanded = railExpanded,
                colors = navColors,
            )
        }
    }
}
