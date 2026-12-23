package com.pixiv.reader.feature.follow.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.feature.follow.data.FollowFeedItem

/**
 * 右列单个类型段：手机单列流，平板瀑布流（列宽 <240dp 会挤压 NovelCard 横版信息区，故取 240dp 下限）。
 */
@Composable
internal fun FollowFeed(
    items: List<FollowFeedItem>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    hasError: Boolean,
    windowClass: WindowSizeClass,
    scrollToTopKey: Int = 0,
    onSearchTag: (String) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onToggleIllustFavorite: (Long, Boolean) -> Unit,
    onToggleNovelFavorite: (Long, Boolean) -> Unit,
) {
    val contentFilter = LocalContentFilter.current
    val visibleItems = remember(items, contentFilter) {
        if (!contentFilter.isActive) {
            items
        } else {
            items.filter { item ->
                when (item) {
                    is FollowFeedItem.IllustItem -> contentFilter.accepts(item.illust)
                    is FollowFeedItem.NovelItem -> contentFilter.accepts(item.novel)
                }
            }
        }
    }
    val visibleIllusts = remember(visibleItems) {
        visibleItems.mapNotNull { (it as? FollowFeedItem.IllustItem)?.illust }
    }
    FollowFeedLayout(
        page = PagedUiState(visibleItems, isLoading, isLoadingMore, hasMore, if (hasError) "" else null),
        rawCount = items.size,
        filterKey = contentFilter,
        isCompact = windowClass == WindowSizeClass.Compact,
        scrollToTopKey = scrollToTopKey,
        onLoadMore = onLoadMore,
        onRetry = onRetry,
        key = { it.key },
    ) { item ->
        FollowFeedItemCard(
            item = item,
            visibleIllusts = visibleIllusts,
            modifier = Modifier.fillMaxWidth(),
            onSearchTag = onSearchTag,
            onOpenIllust = onOpenIllust,
            onOpenNovel = onOpenNovel,
            onOpenUser = onOpenUser,
            onOpenSeries = onOpenSeries,
            onToggleIllustFavorite = onToggleIllustFavorite,
            onToggleNovelFavorite = onToggleNovelFavorite,
        )
    }
}

/** 插画 → IllustCard，小说 → NovelCard。 */
@Composable
private fun FollowFeedItemCard(
    item: FollowFeedItem,
    visibleIllusts: List<Illust>,
    modifier: Modifier = Modifier,
    onSearchTag: (String) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onToggleIllustFavorite: (Long, Boolean) -> Unit,
    onToggleNovelFavorite: (Long, Boolean) -> Unit,
) {
    when (item) {
        is FollowFeedItem.IllustItem -> {
            val illust = item.illust
            IllustCard(
                illust = illust,
                onClick = { onOpenIllust(illust.id) },
                browseItems = { visibleIllusts },
                modifier = modifier,
                onTagClick = onSearchTag,
                onToggleFavorite = { fav -> onToggleIllustFavorite(illust.id, fav) },
                onOpenAuthor = { illust.user?.id?.let(onOpenUser) },
            )
        }

        is FollowFeedItem.NovelItem -> {
            val novel = item.novel
            NovelCard(
                novel = novel.toCardData(),
                onClick = { onOpenNovel(novel.id) },
                coverWidth = 88.dp,
                onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
                onToggleFavorite = { fav -> onToggleNovelFavorite(novel.id, fav) },
                onTagClick = onSearchTag,
                onSeriesClick = { novel.series?.id?.let(onOpenSeries) },
                modifier = modifier,
            )
        }
    }
}

/** 插画/小说前缀区分：混合流内同 id 不会撞 key。 */
private val FollowFeedItem.key: String
    get() = when (this) {
        is FollowFeedItem.IllustItem -> "i_${illust.id}"
        is FollowFeedItem.NovelItem -> "n_${novel.id}"
    }
