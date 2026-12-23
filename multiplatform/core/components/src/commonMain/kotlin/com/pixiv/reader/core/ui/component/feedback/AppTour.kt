package com.pixiv.reader.core.ui.component.feedback

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.svenjacobs.reveal.RevealShape
import com.svenjacobs.reveal.RevealState
import com.svenjacobs.reveal.revealable

/**
 * 主界面交互式聚光灯引导目标（driver.js 风格），跨 core:ui / feature / app 共享键定义，避免 feature 间互依。
 */
enum class AppTourTarget {
    HOME_SEARCH,
    HOME_NOTIFICATIONS,
    HOME_FEED_CHIPS,
    NAV_RAIL_TOGGLE,
    TAB_HOME,
    TAB_MANGA,
    MANGA_TYPE_SWITCHER,
    MANGA_RANKING,
    TAB_NOVEL,
    NOVEL_TABS,
    NOVEL_RANKING,
    TAB_FOLLOW,
    TAB_ME,
    ILLUST_MORE_MENU,
    ILLUST_ACTION_FULLSCREEN,
    ILLUST_ACTION_BOOKMARK,
    ILLUST_ACTION_DOWNLOAD,
    NOVEL_DETAIL_AUTHOR,
    NOVEL_DETAIL_BOOKMARK,
    NOVEL_DETAIL_WATCHLIST,
    NOVEL_DETAIL_DOWNLOAD,
}

/** 由主壳引导宿主下发的 RevealState；未挂载宿主时为 null（预览/单测/子页零开销）。 */
val LocalAppTourRevealState = compositionLocalOf<RevealState?> { null }

/** 将当前组件注册为实景引导高亮目标；未处于主壳引导宿主内时原样返回。 */
@Composable
fun Modifier.appTourTarget(
    target: AppTourTarget,
    shape: RevealShape = RevealShape.RoundRect(16.dp),
    padding: PaddingValues = PaddingValues(6.dp),
): Modifier {
    val state = LocalAppTourRevealState.current ?: return this
    return this.revealable(
        key = target,
        state = state,
        shape = shape,
        padding = padding,
    )
}
