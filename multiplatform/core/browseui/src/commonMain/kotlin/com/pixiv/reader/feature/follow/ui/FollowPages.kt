package com.pixiv.reader.feature.follow.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.component.list.RefreshHapticEffect
import com.pixiv.reader.core.ui.component.list.projectPage
import com.pixiv.reader.feature.follow.data.FollowState
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.layout.FeedPager
import com.pixiv.reader.feature.follow.data.FollowType
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun FollowPages(
    state: PagerState,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    content: @Composable (type: FollowType, current: Boolean) -> Unit,
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        FeedPager(state, isRefreshing, onRefresh, header = { select ->
            PrimaryTabRow(
                selectedTabIndex = state.currentPage,
                modifier = Modifier.statusBarsPadding().heroReturnChrome(),
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                FollowType.entries.forEachIndexed { index, type ->
                    val label = when (type) {
                        FollowType.ALL -> Res.string.follow_tab_all
                        FollowType.NOVEL -> Res.string.follow_tab_novel
                        FollowType.ILLUST -> Res.string.follow_tab_illust
                    }
                    Tab(
                        selected = state.currentPage == index,
                        onClick = { select(index) },
                        text = { Text(stringResource(label)) },
                    )
                }
            }
        }) { page, current -> content(FollowType.entries[page], current) }
    }
}

@Composable
fun <T> FollowTimelinePages(
    pager: PagerState,
    snapshot: FollowState<T>,
    author: Long?,
    filterKey: Any?,
    rows: (List<T>, FollowType, Long?) -> List<T>,
    key: (T) -> Any,
    request: (FollowType, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    scrollToTopKey: Int = 0,
    grid: @Composable (FollowType) -> LazyStaggeredGridState = { rememberLazyStaggeredGridState() },
    visible: ((T) -> Boolean)? = null,
    itemContent: @Composable (T, List<T>) -> Unit,
) {
    RefreshHapticEffect(snapshot.refreshing)
    FollowPages(pager, modifier, snapshot.refreshing, { request(FollowType.ALL, true) }) { type, current ->
        val raw = remember(snapshot.items, type, author) { rows(snapshot.items, type, author) }
        val items = remember(raw, filterKey) { if (visible == null) raw else raw.filter(visible) }
        val page = projectPage(
            items, snapshot.loaded, snapshot.busy && !snapshot.refreshing, snapshot.hasMore(type),
            if (snapshot.hasError(type)) stringResource(Res.string.load_more_failed_retry) else null, current,
        )
        val more = { request(type, false) }
        FollowFeedLayout(
            page, raw.size, filterKey, currentWindowSizeClass() == WindowSizeClass.Compact,
            scrollToTopKey, more, more, key, grid(type),
        ) { item -> itemContent(item, items) }
    }
}
