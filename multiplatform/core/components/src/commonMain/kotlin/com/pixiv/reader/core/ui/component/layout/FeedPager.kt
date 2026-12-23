package com.pixiv.reader.core.ui.component.layout

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.detail.LocalHeroMorphEnabled
import kotlinx.coroutines.launch

/** 相邻页预组合时禁用同名 Hero。整组共用下拉刷新时由外层接管手势。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColumnScope.FeedPager(
    state: PagerState,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    userScrollEnabled: Boolean = true,
    header: @Composable (select: (Int) -> Unit) -> Unit,
    content: @Composable (page: Int, current: Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    header { index -> scope.launch { state.animateScrollToPage(index) } }
    val pages: @Composable (Modifier) -> Unit = { modifier ->
        HorizontalPager(state = state, modifier = modifier, userScrollEnabled = userScrollEnabled) { page ->
            val current = page == state.currentPage
            CompositionLocalProvider(LocalHeroMorphEnabled provides (LocalHeroMorphEnabled.current && current)) {
                content(page, current)
            }
        }
    }
    val modifier = Modifier.fillMaxWidth().weight(1f)
    if (onRefresh == null) {
        pages(modifier)
    } else {
        PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = modifier) {
            pages(Modifier.fillMaxSize())
        }
    }
}
