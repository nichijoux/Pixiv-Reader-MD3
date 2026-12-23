package com.pixiv.reader.core.ranking.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ranking.state.RankingModeInfo
import com.pixiv.reader.core.ui.component.detail.LocalHeroMorphEnabled
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.theme.Spacing
import kotlinx.coroutines.launch
import com.pixiv.reader.shared.design.localizedString as stringResource

/** 漫画/插画排行榜瀑布流最小列宽：必须与 [RankingIllustSkeleton] 同值，否则骨架列数与真实列表不一致。 */
val RANKING_GRID_MIN_COLUMN_WIDTH = 200.dp

private const val CENTERED_TAB_MAX = 4

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RankingPager(
    modes: List<RankingModeInfo>,
    onModeSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    stateKey: String = "",
    initialPage: Int = 0,
    listHeader: (@Composable () -> Unit)? = null,
    content: @Composable (RankingModeInfo, Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { modes.size.coerceAtLeast(1) },
    )

    val activatedModes = remember(stateKey) { mutableStateMapOf<String, Boolean>() }
    val activeMode = modes.getOrNull(pagerState.currentPage)?.value
    LaunchedEffect(activeMode, stateKey) {
        val mode = activeMode ?: return@LaunchedEffect
        // 尚未访问的空邻页保持骨架，已请求的空页可继续分页或进入空态。
        onModeSelect(mode)
        activatedModes[mode] = true
    }

    AdaptiveContentBox(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (listHeader != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heroReturnChrome()
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    listHeader()
                }
            }
            if (modes.size > 1) {
                val selectedTabIndex = pagerState.currentPage.coerceIn(0, (modes.size - 1).coerceAtLeast(0))
                val tabsContent: @Composable () -> Unit = {
                    for (index in modes.indices) {
                        Tab(
                            selected = pagerState.currentPage == index,
                            onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                            text = { Text(stringResource(modes[index].labelRes)) },
                        )
                    }
                }
                if (modes.size <= CENTERED_TAB_MAX) {
                    PrimaryTabRow(
                        modifier = Modifier.heroReturnChrome(),
                        selectedTabIndex = selectedTabIndex,
                        containerColor = MaterialTheme.colorScheme.surface,
                        tabs = tabsContent,
                    )
                } else {
                    PrimaryScrollableTabRow(
                        modifier = Modifier.heroReturnChrome(),
                        selectedTabIndex = selectedTabIndex,
                        edgePadding = Spacing.sm,
                        containerColor = MaterialTheme.colorScheme.surface,
                        tabs = tabsContent,
                    )
                }
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f),
            ) { page ->
                val pageHeroEnabled = LocalHeroMorphEnabled.current && page == pagerState.currentPage
                CompositionLocalProvider(LocalHeroMorphEnabled provides pageHeroEnabled) {
                    val mode = modes.getOrNull(page)
                    if (mode == null) {
                        LoadingBox()
                    } else {
                        content(mode, activatedModes[mode.value] == true)
                    }
                }
            }
        }
    }
}
