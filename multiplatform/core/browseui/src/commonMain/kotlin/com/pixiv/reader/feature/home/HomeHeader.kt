package com.pixiv.reader.feature.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.pager.rememberPagerState
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.layout.FeedPager
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.appTourTarget
import com.pixiv.reader.core.ui.component.input.CompactFilterChip
import com.pixiv.reader.core.ui.theme.Spacing
import com.svenjacobs.reveal.RevealShape
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeTopBar(
    activePage: Int,
    onOpenNotifications: () -> Unit,
    modifier: Modifier = Modifier,
    searchBarVisible: Boolean = true,
    search: @Composable (AnimatedVisibilityScope) -> Unit,
) {
    val motionScheme = MaterialTheme.motionScheme
    TopAppBar(
        modifier = modifier,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedContent(
                    targetState = activePage,
                    transitionSpec = {
                        val dir = if (targetState >= initialState) 1 else -1
                        (slideInVertically(motionScheme.fastSpatialSpec<IntOffset>()) { it / 3 * dir } +
                            fadeIn(motionScheme.fastEffectsSpec())) togetherWith
                            (slideOutVertically(motionScheme.fastEffectsSpec<IntOffset>()) { -it / 3 * dir } +
                                fadeOut(motionScheme.fastEffectsSpec()))
                    },
                    label = "homeTitleSwitch",
                ) { currentTab ->
                    Text(
                        text = if (currentTab == 0) {
                            stringResource(Res.string.home_recommend)
                        } else {
                            stringResource(Res.string.home_follow)
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                Spacer(Modifier.width(12.dp))
                // 外层固定占位盒撑住顶栏高度并承载实景引导坐标；内层互斥 AnimatedVisibility 仅卸载搜索条本体
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .appTourTarget(
                            target = AppTourTarget.HOME_SEARCH,
                            shape = RevealShape.RoundRect(24.dp),
                            padding = PaddingValues(4.dp),
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = searchBarVisible,
                        enter = fadeIn(motionScheme.defaultEffectsSpec()),
                        exit = fadeOut(motionScheme.fastEffectsSpec()),
                    ) {
                        search(this)
                    }
                }
            }
        },
        actions = {
            IconButton(
                onClick = onOpenNotifications,
                modifier = Modifier.appTourTarget(
                    target = AppTourTarget.HOME_NOTIFICATIONS,
                    shape = RevealShape.Circle,
                    padding = PaddingValues(4.dp),
                ),
            ) {
                Icon(
                    Icons.Filled.Notifications,
                    contentDescription = stringResource(Res.string.home_cd_notifications),
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    )
}

@Composable
fun <T> HomeFeedChips(
    activePage: Int,
    onSelect: (Int) -> Unit,
    trendingTags: List<T>,
    tagKey: (T) -> String,
    tagLabel: (T) -> String,
    onSearchTag: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .appTourTarget(
                target = AppTourTarget.HOME_FEED_CHIPS,
                shape = RevealShape.RoundRect(16.dp),
                padding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
            ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        contentPadding = PaddingValues(horizontal = Spacing.mdPlus, vertical = Spacing.xs),
    ) {
        items(2, key = { if (it == 0) "RECOMMEND" else "FOLLOW" }) { index ->
            CompactFilterChip(
                label = stringResource(
                    if (index == 0) Res.string.home_for_you else Res.string.home_follow,
                ),
                selected = index == activePage,
                onClick = { onSelect(index) },
            )
        }
        items(trendingTags, key = tagKey) { tag ->
            AssistChip(
                onClick = { onSearchTag(tagLabel(tag)) },
                label = { Text(tagLabel(tag)) },
            )
        }
    }
}

@Composable
fun <T> ColumnScope.HomeFeedPages(
    active: Int,
    onSelect: (Int) -> Unit,
    trendingTags: List<T>,
    tagKey: (T) -> String,
    tagLabel: (T) -> String,
    onSearchTag: (String) -> Unit,
    reselectKey: Int = 0,
    content: @Composable (page: Int, current: Boolean, scrollToTopKey: Int) -> Unit,
) {
    val pager = rememberPagerState(initialPage = active) { 2 }
    LaunchedEffect(pager.currentPage) {
        if (pager.currentPage != active) onSelect(pager.currentPage)
    }
    LaunchedEffect(active) {
        if (pager.currentPage != active && !pager.isScrollInProgress) pager.animateScrollToPage(active)
    }
    // 重选只回顶当前频道。预组合页和暂时离屏的页都保留各自的锚点。
    var lastReselect by remember { mutableIntStateOf(reselectKey) }
    val scroll = remember { List(pager.pageCount) { mutableIntStateOf(0) } }
    LaunchedEffect(reselectKey) {
        if (lastReselect != reselectKey) {
            lastReselect = reselectKey
            scroll[pager.currentPage].intValue++
        }
    }
    FeedPager(pager, header = { select ->
        HomeFeedChips(
            active, { onSelect(it); select(it) }, trendingTags, tagKey, tagLabel, onSearchTag,
            modifier = Modifier.heroReturnChrome(),
        )
    }) { index, current -> content(index, current, scroll[index].intValue) }
}
