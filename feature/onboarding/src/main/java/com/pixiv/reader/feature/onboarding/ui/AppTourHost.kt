package com.pixiv.reader.feature.onboarding.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.ui.useRail
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.LocalAppTourRevealState
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.feature.onboarding.R
import com.svenjacobs.reveal.Reveal
import com.svenjacobs.reveal.RevealOverlayArrangement
import com.svenjacobs.reveal.RevealOverlayScope
import com.svenjacobs.reveal.effect.dim.DimRevealOverlayEffect
import com.svenjacobs.reveal.rememberRevealState
import com.svenjacobs.reveal.shapes.balloon.Arrow
import com.svenjacobs.reveal.shapes.balloon.Balloon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class TourAnchorZone { TOP_BAR, NAV_BAR, BOTTOM_BAR }

internal const val TOUR_TAB_HOME = "home_tab"
internal const val TOUR_TAB_MANGA = "manga_tab"
internal const val TOUR_TAB_NOVEL = "novel_tab"

internal data class AppTourStep(
    val target: AppTourTarget,
    val zone: TourAnchorZone,
    val icon: ImageVector,
    val accent: Color,
    @param:StringRes val titleRes: Int,
    @param:StringRes val descRes: Int,
    val highlightRes: List<Int> = emptyList(),
    val requiredTab: String? = null,
)

private val PHONE_NAV_HOME_STEP = AppTourStep(
    target = AppTourTarget.TAB_HOME,
    zone = TourAnchorZone.NAV_BAR,
    icon = Icons.Filled.Home,
    accent = SettingAccentBlue,
    titleRes = R.string.tour_home_nav_title,
    descRes = R.string.tour_home_nav_desc,
    highlightRes = listOf(
        R.string.tour_home_nav_tag_top,
        R.string.tour_home_nav_tag_scrub,
        R.string.tour_home_nav_tag_style,
    ),
    requiredTab = TOUR_TAB_HOME,
)

private val RAIL_TOGGLE_STEP = AppTourStep(
    target = AppTourTarget.NAV_RAIL_TOGGLE,
    zone = TourAnchorZone.NAV_BAR,
    icon = Icons.Filled.Menu,
    accent = SettingAccentBlue,
    titleRes = R.string.tour_rail_toggle_title,
    descRes = R.string.tour_rail_toggle_desc,
    highlightRes = listOf(
        R.string.tour_rail_tag_toggle,
        R.string.tour_rail_tag_dual,
        R.string.tour_rail_tag_comment,
    ),
    requiredTab = TOUR_TAB_HOME,
)

private val BASE_TOP_STEPS = listOf(
    AppTourStep(
        target = AppTourTarget.HOME_SEARCH,
        zone = TourAnchorZone.TOP_BAR,
        icon = Icons.Filled.Search,
        accent = SettingAccentBlue,
        titleRes = R.string.tour_search_title,
        descRes = R.string.tour_search_desc,
        highlightRes = listOf(
            R.string.tour_search_tag_filter,
            R.string.tour_search_tag_id,
            R.string.tour_search_tag_special,
            R.string.tour_search_tag_batch,
        ),
        requiredTab = TOUR_TAB_HOME,
    ),
    AppTourStep(
        target = AppTourTarget.HOME_NOTIFICATIONS,
        zone = TourAnchorZone.TOP_BAR,
        icon = Icons.Filled.Notifications,
        accent = SettingAccentAmber,
        titleRes = R.string.tour_notifications_title,
        descRes = R.string.tour_notifications_desc,
        highlightRes = listOf(
            R.string.tour_notifications_tag_interact,
            R.string.tour_notifications_tag_group,
            R.string.tour_notifications_tag_download,
        ),
        requiredTab = TOUR_TAB_HOME,
    ),
    AppTourStep(
        target = AppTourTarget.HOME_FEED_CHIPS,
        zone = TourAnchorZone.TOP_BAR,
        icon = Icons.Filled.AutoAwesome,
        accent = SettingAccentViolet,
        titleRes = R.string.tour_feed_title,
        descRes = R.string.tour_feed_desc,
        highlightRes = listOf(
            R.string.tour_feed_tag_swipe,
            R.string.tour_feed_tag_related,
            R.string.tour_feed_tag_card,
            R.string.tour_feed_tag_private,
        ),
        requiredTab = TOUR_TAB_HOME,
    ),
)

private val BASE_NAV_STEPS = listOf(
    AppTourStep(
        target = AppTourTarget.TAB_MANGA,
        zone = TourAnchorZone.NAV_BAR,
        icon = Icons.Filled.Collections,
        accent = SettingAccentViolet,
        titleRes = R.string.tour_manga_title,
        descRes = R.string.tour_manga_desc,
        highlightRes = listOf(
            R.string.tour_manga_tag_stream,
            R.string.tour_manga_tag_date,
            R.string.tour_manga_tag_series,
            R.string.tour_manga_tag_ugoira,
        ),
        requiredTab = TOUR_TAB_MANGA,
    ),
    AppTourStep(
        target = AppTourTarget.MANGA_TYPE_SWITCHER,
        zone = TourAnchorZone.TOP_BAR,
        icon = Icons.Filled.Tune,
        accent = SettingAccentViolet,
        titleRes = R.string.tour_manga_switcher_title,
        descRes = R.string.tour_manga_switcher_desc,
        highlightRes = listOf(
            R.string.tour_manga_switcher_tag_illust,
            R.string.tour_manga_switcher_tag_manga,
            R.string.tour_manga_switcher_tag_ugoira,
        ),
        requiredTab = TOUR_TAB_MANGA,
    ),
    AppTourStep(
        target = AppTourTarget.MANGA_RANKING,
        zone = TourAnchorZone.TOP_BAR,
        icon = Icons.Filled.Leaderboard,
        accent = SettingAccentAmber,
        titleRes = R.string.tour_manga_ranking_title,
        descRes = R.string.tour_manga_ranking_desc,
        highlightRes = listOf(
            R.string.tour_manga_ranking_tag_modes,
            R.string.tour_manga_ranking_tag_date,
            R.string.tour_manga_ranking_tag_watchlist,
        ),
        requiredTab = TOUR_TAB_MANGA,
    ),
    AppTourStep(
        target = AppTourTarget.TAB_NOVEL,
        zone = TourAnchorZone.NAV_BAR,
        icon = Icons.AutoMirrored.Filled.MenuBook,
        accent = SettingAccentTeal,
        titleRes = R.string.tour_novel_title,
        descRes = R.string.tour_novel_desc,
        highlightRes = listOf(
            R.string.tour_novel_tag_theme,
            R.string.tour_novel_tag_convert,
            R.string.tour_novel_tag_export,
            R.string.tour_novel_tag_local,
        ),
        requiredTab = TOUR_TAB_NOVEL,
    ),
    AppTourStep(
        target = AppTourTarget.NOVEL_TABS,
        zone = TourAnchorZone.TOP_BAR,
        icon = Icons.Filled.ViewCarousel,
        accent = SettingAccentTeal,
        titleRes = R.string.tour_novel_tabs_title,
        descRes = R.string.tour_novel_tabs_desc,
        highlightRes = listOf(
            R.string.tour_novel_tabs_tag_rec,
            R.string.tour_novel_tabs_tag_follow,
            R.string.tour_novel_tabs_tag_watch,
            R.string.tour_novel_tabs_tag_resume,
        ),
        requiredTab = TOUR_TAB_NOVEL,
    ),
    AppTourStep(
        target = AppTourTarget.NOVEL_RANKING,
        zone = TourAnchorZone.TOP_BAR,
        icon = Icons.Filled.Leaderboard,
        accent = SettingAccentAmber,
        titleRes = R.string.tour_novel_ranking_title,
        descRes = R.string.tour_novel_ranking_desc,
        highlightRes = listOf(
            R.string.tour_novel_ranking_tag_list,
            R.string.tour_novel_ranking_tag_lang,
            R.string.tour_novel_ranking_tag_default,
        ),
        requiredTab = TOUR_TAB_NOVEL,
    ),
    AppTourStep(
        target = AppTourTarget.TAB_FOLLOW,
        zone = TourAnchorZone.NAV_BAR,
        icon = Icons.Filled.Favorite,
        accent = SettingAccentPink,
        titleRes = R.string.tour_follow_title,
        descRes = R.string.tour_follow_desc,
        highlightRes = listOf(
            R.string.tour_follow_tag_creator,
            R.string.tour_follow_tag_sort,
            R.string.tour_follow_tag_similar,
        ),
    ),
    AppTourStep(
        target = AppTourTarget.TAB_ME,
        zone = TourAnchorZone.NAV_BAR,
        icon = Icons.Filled.Person,
        accent = SettingAccentGreen,
        titleRes = R.string.tour_me_title,
        descRes = R.string.tour_me_desc,
        highlightRes = listOf(
            R.string.tour_me_tag_eco,
            R.string.tour_me_tag_filter,
            R.string.tour_me_tag_batch,
            R.string.tour_me_tag_template,
        ),
    ),
)

private val ILLUST_DETAIL_STEPS = listOf(
    AppTourStep(
        target = AppTourTarget.ILLUST_MORE_MENU,
        zone = TourAnchorZone.TOP_BAR,
        icon = Icons.Filled.MoreVert,
        accent = SettingAccentBlue,
        titleRes = R.string.tour_illust_more_title,
        descRes = R.string.tour_illust_more_desc,
        highlightRes = listOf(
            R.string.tour_illust_more_tag_swipe,
            R.string.tour_illust_more_tag_private,
            R.string.tour_illust_more_tag_original,
        ),
    ),
    AppTourStep(
        target = AppTourTarget.ILLUST_ACTION_FULLSCREEN,
        zone = TourAnchorZone.BOTTOM_BAR,
        icon = Icons.Filled.Fullscreen,
        accent = SettingAccentViolet,
        titleRes = R.string.tour_illust_viewer_title,
        descRes = R.string.tour_illust_viewer_desc,
        highlightRes = listOf(
            R.string.tour_illust_viewer_tag_zoom,
            R.string.tour_illust_viewer_tag_pages,
            R.string.tour_illust_viewer_tag_ugoira,
        ),
    ),
    AppTourStep(
        target = AppTourTarget.ILLUST_ACTION_BOOKMARK,
        zone = TourAnchorZone.BOTTOM_BAR,
        icon = Icons.Filled.Favorite,
        accent = SettingAccentPink,
        titleRes = R.string.tour_illust_bookmark_title,
        descRes = R.string.tour_illust_bookmark_desc,
        highlightRes = listOf(
            R.string.tour_illust_bookmark_tag_tap,
            R.string.tour_illust_bookmark_tag_long,
            R.string.tour_illust_bookmark_tag_related,
        ),
    ),
    AppTourStep(
        target = AppTourTarget.ILLUST_ACTION_DOWNLOAD,
        zone = TourAnchorZone.BOTTOM_BAR,
        icon = Icons.Filled.Download,
        accent = SettingAccentTeal,
        titleRes = R.string.tour_illust_download_title,
        descRes = R.string.tour_illust_download_desc,
        highlightRes = listOf(
            R.string.tour_illust_download_tag_template,
            R.string.tour_illust_download_tag_author_dir,
            R.string.tour_illust_download_tag_comments,
        ),
    ),
)

private val NOVEL_DETAIL_STEPS = listOf(
    AppTourStep(
        target = AppTourTarget.NOVEL_DETAIL_AUTHOR,
        zone = TourAnchorZone.TOP_BAR,
        icon = Icons.AutoMirrored.Filled.MenuBook,
        accent = SettingAccentTeal,
        titleRes = R.string.tour_novel_detail_read_title,
        descRes = R.string.tour_novel_detail_read_desc,
        highlightRes = listOf(
            R.string.tour_novel_detail_read_tag_follow,
            R.string.tour_novel_detail_read_tag_theme,
            R.string.tour_novel_detail_read_tag_convert,
            R.string.tour_novel_detail_read_tag_toc,
        ),
    ),
    AppTourStep(
        target = AppTourTarget.NOVEL_DETAIL_BOOKMARK,
        zone = TourAnchorZone.BOTTOM_BAR,
        icon = Icons.Filled.Favorite,
        accent = SettingAccentPink,
        titleRes = R.string.tour_novel_detail_bookmark_title,
        descRes = R.string.tour_novel_detail_bookmark_desc,
        highlightRes = listOf(
            R.string.tour_novel_detail_bookmark_tag_tap,
            R.string.tour_novel_detail_bookmark_tag_private,
            R.string.tour_novel_detail_bookmark_tag_tags,
        ),
    ),
    AppTourStep(
        target = AppTourTarget.NOVEL_DETAIL_WATCHLIST,
        zone = TourAnchorZone.BOTTOM_BAR,
        icon = Icons.Filled.NotificationsActive,
        accent = SettingAccentAmber,
        titleRes = R.string.tour_novel_detail_watch_title,
        descRes = R.string.tour_novel_detail_watch_desc,
        highlightRes = listOf(
            R.string.tour_novel_detail_watch_tag_series,
            R.string.tour_novel_detail_watch_tag_toc,
            R.string.tour_novel_detail_watch_tag_progress,
        ),
    ),
    AppTourStep(
        target = AppTourTarget.NOVEL_DETAIL_DOWNLOAD,
        zone = TourAnchorZone.BOTTOM_BAR,
        icon = Icons.Filled.Download,
        accent = SettingAccentBlue,
        titleRes = R.string.tour_novel_detail_export_title,
        descRes = R.string.tour_novel_detail_export_desc,
        highlightRes = listOf(
            R.string.tour_novel_detail_export_tag_formats,
            R.string.tour_novel_detail_export_tag_series,
            R.string.tour_novel_detail_export_tag_local,
        ),
    ),
)

internal fun tourStepsFor(useRail: Boolean): List<AppTourStep> = buildList {
    addAll(BASE_TOP_STEPS)
    add(if (useRail) RAIL_TOGGLE_STEP else PHONE_NAV_HOME_STEP)
    addAll(BASE_NAV_STEPS)
}

internal fun illustDetailTourSteps(): List<AppTourStep> = ILLUST_DETAIL_STEPS

internal fun novelDetailTourSteps(): List<AppTourStep> = NOVEL_DETAIL_STEPS

/** 旋转或折叠屏跨越 600dp 阈值时，按目标键恢复步骤索引；手机/平板专属导航步骤互相对映。 */
internal fun resolveTourStepIndex(steps: List<AppTourStep>, currentTarget: AppTourTarget?): Int {
    if (steps.isEmpty() || currentTarget == null) return 0
    val exact = steps.indexOfFirst { it.target == currentTarget }
    if (exact >= 0) return exact
    val mirrored = when (currentTarget) {
        AppTourTarget.NAV_RAIL_TOGGLE -> AppTourTarget.TAB_HOME
        AppTourTarget.TAB_HOME -> AppTourTarget.NAV_RAIL_TOGGLE
        else -> null
    }
    if (mirrored != null) {
        val mapped = steps.indexOfFirst { it.target == mirrored }
        if (mapped >= 0) return mapped
    }
    return 0
}

/**
 * 登录后实景聚光灯引导宿主（基于 svenjacobs/reveal，driver.js 风格）：
 * 通过 [LocalAppTourRevealState] 跨模块收集主壳与各主 Tab 真实控件坐标，
 * 支持自动切换至「作品 / 小说」页签高亮页内控件、横竖屏/分屏切换续播与跳过。
 */
@Composable
fun AppTourHost(
    active: Boolean,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    onRequireTab: (String) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val useRail = currentWindowSizeClass().useRail()
    val steps = remember(useRail) { tourStepsFor(useRail) }
    SpotlightTourHost(
        active = active,
        steps = steps,
        useRail = useRail,
        onFinish = onFinish,
        onRequireTab = onRequireTab,
        initialDelayMs = 240L,
        finishWhenMissing = true,
        modifier = modifier,
        content = content,
    )
}

/** 作品详情页首次进入实景引导宿主。 */
@Composable
fun IllustDetailTourHost(
    active: Boolean,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val useRail = currentWindowSizeClass().useRail()
    val steps = remember { illustDetailTourSteps() }
    SpotlightTourHost(
        active = active,
        steps = steps,
        useRail = useRail,
        onFinish = onFinish,
        initialDelayMs = 380L,
        finishWhenMissing = false,
        modifier = modifier,
        content = content,
    )
}

/** 小说详情页首次进入实景引导宿主。 */
@Composable
fun NovelDetailTourHost(
    active: Boolean,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val useRail = currentWindowSizeClass().useRail()
    val steps = remember { novelDetailTourSteps() }
    SpotlightTourHost(
        active = active,
        steps = steps,
        useRail = useRail,
        onFinish = onFinish,
        initialDelayMs = 380L,
        finishWhenMissing = false,
        modifier = modifier,
        content = content,
    )
}

@Composable
private fun SpotlightTourHost(
    active: Boolean,
    steps: List<AppTourStep>,
    useRail: Boolean,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    onRequireTab: (String) -> Unit = {},
    initialDelayMs: Long = 240L,
    // 详情页数据异步加载：未等到目标时保持等待而非误标记为已完成
    finishWhenMissing: Boolean = true,
    content: @Composable () -> Unit,
) {
    val revealState = rememberRevealState()
    val scope = rememberCoroutineScope()
    val haptic = rememberHapticCue()
    var currentTarget by rememberSaveable { mutableStateOf<AppTourTarget?>(null) }
    var lastRequestedTab by rememberSaveable { mutableStateOf<String?>(null) }
    val stepIndex = resolveTourStepIndex(steps, currentTarget)

    fun finishTour() {
        scope.launch {
            currentTarget = null
            lastRequestedTab = null
            revealState.hide()
            onFinish()
        }
    }

    suspend fun revealStepIfPossible(step: AppTourStep): Boolean {
        val requiredTab = step.requiredTab
        val switchedTab = requiredTab != null && requiredTab != lastRequestedTab
        if (requiredTab != null) {
            lastRequestedTab = requiredTab
            onRequireTab(requiredTab)
        }
        // 页内目标切换 Tab 后等待 KeepAliveTabContainer 过渡落定，避免挖孔落在位移动画中途
        if (switchedTab && step.zone != TourAnchorZone.NAV_BAR) {
            delay(260)
        }
        val attempts = if (switchedTab || step.zone == TourAnchorZone.TOP_BAR) 12 else 4
        repeat(attempts) { attempt ->
            if (revealState.containsRevealable(step.target) && revealState.tryReveal(step.target)) {
                currentTarget = step.target
                return true
            }
            if (attempt < attempts - 1) delay(50)
        }
        return false
    }

    fun moveToStep(targetIndex: Int) {
        scope.launch {
            val direction = if (targetIndex >= stepIndex) 1 else -1
            var idx = targetIndex
            while (idx in steps.indices) {
                if (revealStepIfPossible(steps[idx])) {
                    return@launch
                }
                idx += direction
            }
            currentTarget = null
            lastRequestedTab = null
            revealState.hide()
            onFinish()
        }
    }

    fun goNext() {
        haptic(PixivHaptics.HapticCue.SELECT)
        if (stepIndex < steps.lastIndex) {
            moveToStep(stepIndex + 1)
        } else {
            finishTour()
        }
    }

    fun goPrevious() {
        if (stepIndex > 0) {
            haptic(PixivHaptics.HapticCue.SELECT)
            moveToStep(stepIndex - 1)
        }
    }

    LaunchedEffect(active, useRail) {
        if (!active || steps.isEmpty()) {
            currentTarget = null
            lastRequestedTab = null
            revealState.hide()
            return@LaunchedEffect
        }
        val desiredIndex = resolveTourStepIndex(steps, currentTarget)
        val desiredStep = steps[desiredIndex]
        desiredStep.requiredTab?.let { tab ->
            lastRequestedTab = tab
            onRequireTab(tab)
        }
        delay(initialDelayMs)
        if (finishWhenMissing) {
            repeat(20) {
                if (revealState.containsRevealable(desiredStep.target) &&
                    revealState.tryReveal(desiredStep.target)
                ) {
                    currentTarget = desiredStep.target
                    return@LaunchedEffect
                }
                delay(60)
            }
            val fallbackIndex = steps.indexOfFirst { revealState.containsRevealable(it.target) }
            if (fallbackIndex >= 0 && revealState.tryReveal(steps[fallbackIndex].target)) {
                currentTarget = steps[fallbackIndex].target
            } else {
                currentTarget = null
                lastRequestedTab = null
                onFinish()
            }
        } else {
            // 详情页需等真实正文与底栏挂载后才触发，避免网络加载期误判结束或点亮骨架
            val gateTarget = steps.last().target
            while (active) {
                if (revealState.containsRevealable(gateTarget) &&
                    revealState.containsRevealable(desiredStep.target)
                ) {
                    delay(120)
                    if (revealState.tryReveal(desiredStep.target)) {
                        currentTarget = desiredStep.target
                        return@LaunchedEffect
                    }
                }
                delay(120)
            }
        }
    }

    BackHandler(enabled = active && revealState.isVisible) {
        if (stepIndex > 0) goPrevious() else finishTour()
    }

    CompositionLocalProvider(LocalAppTourRevealState provides revealState) {
        Reveal(
            modifier = modifier.fillMaxSize(),
            revealState = revealState,
            overlayEffect = DimRevealOverlayEffect(color = Color.Black.copy(alpha = 0.72f)),
            onRevealableClick = { goNext() },
            onOverlayClick = { goNext() },
            overlayContent = { key ->
                val target = key as? AppTourTarget ?: return@Reveal
                val index = steps.indexOfFirst { it.target == target }
                if (index < 0) return@Reveal
                val step = steps[index]
                TourPopoverBalloon(
                    step = step,
                    stepIndex = index,
                    totalSteps = steps.size,
                    useRail = useRail,
                    onPrevious = ::goPrevious,
                    onNext = ::goNext,
                    onSkip = ::finishTour,
                )
            },
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RevealOverlayScope.TourPopoverBalloon(
    step: AppTourStep,
    stepIndex: Int,
    totalSteps: Int,
    useRail: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    // anchorToReveal=true 让箭头始终指向目标中心（通知图标靠右或侧栏项靠上下边缘时气泡避让后仍对准目标）
    val (alignModifier, arrow) = when {
        step.zone == TourAnchorZone.TOP_BAR -> Pair(
            Modifier.align(RevealOverlayArrangement.Bottom),
            Arrow.top(anchorToReveal = true),
        )
        step.zone == TourAnchorZone.BOTTOM_BAR -> Pair(
            Modifier.align(RevealOverlayArrangement.Top),
            Arrow.bottom(anchorToReveal = true),
        )
        useRail -> Pair(
            Modifier.align(RevealOverlayArrangement.End),
            Arrow.start(anchorToReveal = true),
        )
        else -> Pair(
            Modifier.align(RevealOverlayArrangement.Top),
            Arrow.bottom(anchorToReveal = true),
        )
    }
    val maxBalloonWidth = if (useRail) 376.dp else 328.dp
    val accent = resolveAccent(step.accent)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val pillAlpha = if (dark) 0.18f else 0.12f
    val denseDots = totalSteps > 8
    val dotSpacing = if (denseDots) 4.dp else 5.dp
    val dotHeight = if (denseDots) 5.dp else 6.dp
    val dotActiveWidth = if (denseDots) 14.dp else 16.dp
    val dotIdleWidth = if (denseDots) 5.dp else 6.dp

    Balloon(
        arrow = arrow,
        backgroundColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        cornerRadius = 20.dp,
        elevation = 8.dp,
        modifier = alignModifier
            .padding(horizontal = Spacing.md, vertical = Spacing.sm)
            .widthIn(max = maxBalloonWidth),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.lg),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccentIconBadge(
                    icon = step.icon,
                    accent = step.accent,
                    size = Sizes.s36,
                    cornerRadius = 10.dp,
                    iconSize = Sizes.s18,
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = Spacing.smPlus),
                ) {
                    Text(
                        text = stringResource(step.titleRes),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.tour_step_counter, stepIndex + 1, totalSteps),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = accent,
                    )
                }
                TextButton(
                    onClick = onSkip,
                    contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = 0.dp),
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_skip),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(Spacing.smPlus))

            Text(
                text = stringResource(step.descRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (step.highlightRes.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.md))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                ) {
                    step.highlightRes.forEach { tagRes ->
                        Text(
                            text = stringResource(tagRes),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = accent,
                            modifier = Modifier
                                .clip(AppShapes.pill)
                                .background(accent.copy(alpha = pillAlpha))
                                .padding(horizontal = Spacing.smPlus, vertical = Spacing.xs),
                        )
                    }
                }
            }

            Spacer(Modifier.height(Spacing.lg))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(dotSpacing)) {
                    repeat(totalSteps) { dotIdx ->
                        val selected = dotIdx == stepIndex
                        val dotWidth by animateDpAsState(
                            targetValue = if (selected) dotActiveWidth else dotIdleWidth,
                            label = "tour_dot_$dotIdx",
                        )
                        Box(
                            modifier = Modifier
                                .height(dotHeight)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(
                                    if (selected) accent
                                    else MaterialTheme.colorScheme.outlineVariant,
                                ),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (stepIndex > 0) {
                    TextButton(
                        onClick = onPrevious,
                        contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = 0.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.tour_prev),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    Spacer(Modifier.width(Spacing.xs))
                }
                Button(
                    onClick = onNext,
                    shape = AppShapes.pill,
                    contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.xs),
                ) {
                    Text(
                        text = stringResource(
                            if (stepIndex == totalSteps - 1) R.string.tour_done else R.string.onboarding_next,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
