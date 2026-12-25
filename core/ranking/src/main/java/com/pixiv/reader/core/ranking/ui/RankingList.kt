package com.pixiv.reader.core.ranking.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ranking.state.RankingModeInfo
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.acceptsAny
import com.pixiv.reader.core.ui.state.PagedState

/**
 * 通用排行榜容器（漫画/插画/小说复用）。
 *
 * 每页只 collect **自己 mode** 的 [PagedState]（实例由调用方 ViewModel 缓存、数据驻留 VM）：已加载段滑动切回
 * 直接显示、不重复请求；[AnimatedContent] 的 targetState 用**该页自身内容状态**，首次数据到位纯淡入，切回已就绪页
 * 不重播过渡。
 *
 * [filter] 只隐藏不匹配项，名次仍取原列表位置；[filter] 的过滤行为变化时调用方**必须**传不同的 [filterKey]，
 * 否则会沿用旧过滤结果。[stateKey]（如日期筛选）变更时各页按新维度取新 [PagedState] 并重新触发加载。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> RankingList(
    modes: List<RankingModeInfo>,
    onModeSelect: (String) -> Unit,
    stateFor: (String) -> PagedState<T>,
    onRetry: (String) -> Unit,
    onLoadMore: (String) -> Unit,
    modifier: Modifier = Modifier,
    emptyText: String,
    filter: ((T) -> Boolean)? = null,
    filterKey: (String) -> Any? = { null },
    filteredEmptyText: String? = null,
    skeleton: @Composable () -> Unit = {},
    gridMinColumnWidth: Dp? = null,
    stateKey: String = "",
    listHeader: (@Composable () -> Unit)? = null,
    itemContent: @Composable (T, Int) -> Unit,
) {
    RankingPager(
        modes = modes,
        onModeSelect = onModeSelect,
        modifier = modifier,
        stateKey = stateKey,
        listHeader = listHeader,
    ) { mode, isActivated ->
        // 该页独立的 PagedState；stateKey 变更时按新复合键取到新实例并重新加载
        val paged = remember(mode.value, stateKey) { stateFor(mode.value) }
        val items by paged.items.collectAsStateWithLifecycle()
        val ranks by paged.ranks.collectAsStateWithLifecycle()
        val isLoading by paged.isLoading.collectAsStateWithLifecycle()
        val isLoadingMore by paged.isLoadingMore.collectAsStateWithLifecycle()
        val hasMore by paged.hasMore.collectAsStateWithLifecycle()
        val error by paged.error.collectAsStateWithLifecycle()
        val contentFilter = LocalContentFilter.current
        RankingContent(
            mode = mode,
            isActivated = isActivated,
            items = items,
            isLoading = isLoading,
            isLoadingMore = isLoadingMore,
            hasMore = hasMore,
            error = error,
            onRetry = onRetry,
            onLoadMore = onLoadMore,
            emptyText = emptyText,
            hasContentFilter = contentFilter.isActive,
            filter = if (!contentFilter.isActive && filter == null) null else {
                { item -> contentFilter.acceptsAny(item) && (filter == null || filter(item)) }
            },
            filterKey = filterKey(mode.value) to contentFilter,
            filteredEmptyText = filteredEmptyText,
            gridMinColumnWidth = gridMinColumnWidth,
            itemContent = { item, position -> itemContent(item, ranks.getOrNull(position - 1) ?: position) },
            skeleton = skeleton,
        )
    }
}
