package com.pixiv.reader.core.ui.component.layout

import com.pixiv.reader.shared.MainTab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import com.pixiv.reader.core.ui.component.input.SelectionFeedback
import com.pixiv.reader.core.ui.component.input.pressScale
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.BottomNavBarStyle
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
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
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

@Composable
fun rememberMainNavigationItems(): List<AdaptiveNavItem> {
    val home = stringResource(Res.string.main_tab_home)
    val manga = stringResource(Res.string.main_tab_manga)
    val novel = stringResource(Res.string.main_tab_novel)
    val follow = stringResource(Res.string.main_tab_follow)
    val me = stringResource(Res.string.main_tab_me)
    return remember(home, manga, novel, follow, me) { mainNavigationItems(home, manga, novel, follow, me) }
}

fun mainNavigationItems(home: String, manga: String, novel: String, follow: String, me: String): List<AdaptiveNavItem> = listOf(
    AdaptiveNavItem(
        MainTab.HOME.route,
        home,
        Icons.Filled.Home,
        accent = SettingAccentBlue,
        tourTarget = AppTourTarget.TAB_HOME,
    ),
    AdaptiveNavItem(
        MainTab.MANGA.route,
        manga,
        Icons.Filled.Collections,
        accent = SettingAccentViolet,
        tourTarget = AppTourTarget.TAB_MANGA,
    ),
    AdaptiveNavItem(
        MainTab.NOVEL.route,
        novel,
        Icons.AutoMirrored.Filled.MenuBook,
        accent = SettingAccentTeal,
        tourTarget = AppTourTarget.TAB_NOVEL,
    ),
    AdaptiveNavItem(
        MainTab.FOLLOW.route,
        follow,
        Icons.Filled.Favorite,
        accent = SettingAccentPink,
        tourTarget = AppTourTarget.TAB_FOLLOW,
    ),
    AdaptiveNavItem(
        MainTab.ME.route,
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
    style: BottomNavBarStyle = LocalBottomNavBarStyle.current,
    preview: Boolean = false,
) {
    val haptic = rememberHapticCue()
    val railState = key(style) { rememberWideNavigationRailState() }
    val railScope = rememberCoroutineScope()
    val railExpanded = railState.targetValue == WideNavigationRailValue.Expanded
    val floatingStyle = style == BottomNavBarStyle.FLOATING_CAPSULE
    val toggle: @Composable () -> Unit = {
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
    }
    val railItems: @Composable () -> Unit = {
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
            SelectionFeedback { feedback ->
                val interaction = remember { MutableInteractionSource() }
                WideNavigationRailItem(
                    modifier = tourModifier.then(feedback).pressScale(interaction),
                    interactionSource = interaction,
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

    val insets = if (preview) Modifier else Modifier.windowInsetsPadding(WideNavigationRailDefaults.windowInsets)
    BoxWithConstraints(Modifier.fillMaxHeight().then(insets)) {
        // M3 默认菜单和五个页签在矮窗口中会截断最后一项，紧凑布局固定菜单并允许列表滚动。
        val compact = !preview && (floatingStyle || maxHeight < 480.dp)
        WideNavigationRail(
            state = railState,
            modifier = Modifier.fillMaxHeight(),
            header = if (compact || preview) null else toggle,
            windowInsets = WindowInsets(0, 0, 0, 0),
            contentPadding = if (compact || preview) PaddingValues(0.dp) else WideNavigationRailDefaults.ContentPadding,
            arrangement = if (preview) Arrangement.Center else WideNavigationRailDefaults.arrangement,
        ) {
            when {
                floatingStyle && !railExpanded ->
                    FloatingRail(items, selectedRoute, onSelect, haptic, if (preview) null else toggle)
                compact -> Column(Modifier.fillMaxHeight().padding(vertical = Spacing.sm)) {
                    Box(Modifier.width(CollapsedRailWidth), contentAlignment = Alignment.Center) { toggle() }
                    Column(Modifier.padding(top = Spacing.sm).verticalScroll(rememberScrollState())) { railItems() }
                }
                else -> railItems()
            }
        }
    }
}

val CollapsedRailWidth = FloatingNavBarHeight + FloatingNavHorizontalMargin * 2

@Composable
private fun FloatingRail(
    items: List<AdaptiveNavItem>,
    selectedRoute: String?,
    onSelect: (String) -> Unit,
    haptic: (PixivHaptics.HapticCue) -> Unit,
    toggle: (@Composable () -> Unit)?,
) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(vertical = Spacing.sm)) {
        val header = if (toggle == null) 0.dp else Sizes.s48
        if (toggle != null) Box(Modifier.align(Alignment.TopCenter).size(Sizes.s48)) { toggle() }
        if (items.isEmpty()) return@BoxWithConstraints
        val available = maxHeight - header
        val minimum = Sizes.s48 * items.size + FloatingNavInnerPadding * 2
        val preferred = 60.dp * items.size + FloatingNavInnerPadding * 2
        // 保留菜单同等高度的底部空间，优先缩短单项间距，避免短窗口里的胶囊向下偏移。
        val height = (maxHeight - (header + Spacing.sm) * 2).coerceIn(minimum, preferred)
        val top = ((maxHeight - height) / 2).coerceAtLeast(header)
        // 极矮的分屏优先保证触摸区域，纵向拖动让给滚动容器。
        val scroll = available < minimum
        Box(
            Modifier.fillMaxSize().padding(top = top)
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            contentAlignment = Alignment.TopCenter,
        ) {
            FloatingBarSurface(Modifier.size(FloatingNavBarHeight, height)) {
                NavBarSliderTrack(
                    items = items,
                    selectedRoute = selectedRoute,
                    onSelect = onSelect,
                    haptic = haptic,
                    floating = true,
                    vertical = true,
                    scrubEnabled = !scroll,
                    modifier = Modifier.fillMaxSize().padding(FloatingNavInnerPadding),
                )
            }
        }
    }
}
