package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pixiv.api.model.Illust
import com.pixiv.api.model.MangaSeriesItem
import com.pixiv.api.model.Novel
import com.pixiv.api.model.NovelSeriesItem
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.core.ui.component.card.CreatorProfileCard
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.card.SeriesCard
import com.pixiv.reader.core.ui.component.card.SeriesCardData
import com.pixiv.reader.core.ui.component.card.toCreatorProfile
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.list.PagedFeed
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.shared.resources.*

@Composable
internal fun SectionIllust(
    paged: PagedState<Illust>,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
) {
    PagedFeed(
        paged = paged,
        emptyText = stringResource(R.string.user_empty_illust),
        onRetry = onRetry,
    ) { state ->
        IllustWaterfallGrid(
            illusts = state.items,
            onItemClick = onOpenIllust,
            onLoadMore = onLoadMore,
            hasMore = state.hasMore,
            isLoadingMore = state.isLoadingMore,
            error = state.error,
            // Scaffold 已不垫内容，尾部需自行避开系统导航栏
            contentPadding = PaddingValues(
                start = Spacing.md,
                end = Spacing.md,
                top = Spacing.xs,
                bottom = Spacing.xl + LocalNavBarBottomPadding.current +
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            ),
            onToggleFavorite = onToggleFavorite,
            onOpenUser = onOpenUser,
        )
    }
}

@Composable
internal fun SectionNovel(
    paged: PagedState<Novel>,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    onTagClick: (String) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
) {
    val motionScheme = MaterialTheme.motionScheme
    PagedUserColumn(
        paged = paged.collectAsPagedUiState(),
        emptyTextRes = Res.string.user_empty_novel,
        onRetry = onRetry,
        onLoadMore = onLoadMore,
        itemKey = { _, novel -> novel.id },
    ) { novel ->
        NovelCard(
            novel = novel.toCardData(),
            onClick = { onOpenNovel(novel.id) },
            onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
            onToggleFavorite = { fav -> onToggleFavorite(novel.id, fav) },
            onTagClick = onTagClick,
            onSeriesClick = { novel.series?.id?.let(onOpenSeries) },
            modifier = animateFeedItem(Modifier, motionScheme),
        )
    }
}

@Composable
internal fun SectionSeries(
    paged: PagedState<NovelSeriesItem>,
    infos: Map<Long, SeriesDetailInfo>,
    mangaPaged: PagedState<MangaSeriesItem>,
    onOpenSeries: (Long) -> Unit,
    onOpenMangaSeries: (Long) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onRetryManga: () -> Unit,
    onLoadMoreManga: () -> Unit,
) {
    var mangaTab by rememberSaveable { mutableStateOf(false) }
    val motionScheme = MaterialTheme.motionScheme
    Column(modifier = Modifier.fillMaxSize()) {
        UserSeriesChooser(mangaTab) { mangaTab = it }
        if (!mangaTab) {
            PagedUserColumn(
                paged = paged.collectAsPagedUiState(),
                emptyTextRes = Res.string.user_empty_series,
                onRetry = onRetry,
                onLoadMore = onLoadMore,
                itemKey = { _, series -> series.id },
            ) { series ->
                val info = infos[series.id]
                SeriesCard(
                    data = SeriesCardData(
                        title = series.title.orEmpty(),
                        caption = series.caption,
                        coverUrl = info?.coverUrl,
                        partsCount = series.content_count,
                        totalChars = series.total_character_count,
                        isConcluded = series.is_concluded,
                        // 与追更页一致：作者行显示最近更新时间，不显示已追更徽章
                        updatedAt = info?.updatedAt?.take(10),
                        authorName = series.user?.name,
                        authorAvatarUrl = series.user?.profile_image_urls?.best(),
                    ),
                    onClick = { onOpenSeries(series.id) },
                    modifier = animateFeedItem(Modifier, motionScheme),
                )
            }
        } else {
            PagedUserColumn(
                paged = mangaPaged.collectAsPagedUiState(),
                emptyTextRes = Res.string.user_empty_manga_series,
                onRetry = onRetryManga,
                onLoadMore = onLoadMoreManga,
                itemKey = { _, series -> series.id },
                // 独立 key 与小说系列列表的 footer 区分（历史行为）
                loadMoreKey = "load_more_manga",
            ) { series ->
                SeriesCard(
                    data = SeriesCardData(
                        title = series.title.orEmpty(),
                        caption = series.caption,
                        coverUrl = series.cover_image_urls?.medium
                            ?: series.cover_image_urls?.square_medium,
                        partsCount = series.series_work_count,
                        authorName = series.user?.name,
                        authorAvatarUrl = series.user?.profile_image_urls?.best(),
                    ),
                    onClick = { onOpenMangaSeries(series.id) },
                    modifier = animateFeedItem(Modifier, motionScheme),
                )
            }
        }
    }
}

@Composable
internal fun SectionRelatedUsers(
    paged: PagedState<UserPreview>,
    onOpenUser: (Long) -> Unit,
    onToggleFollow: (Long, Boolean) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
) {
    PagedUserColumn(
        paged = paged.collectAsPagedUiState(),
        emptyTextRes = Res.string.user_empty_related,
        onRetry = onRetry,
        onLoadMore = onLoadMore,
        itemKey = { index, preview -> "related_user_${preview.user?.id}_$index" },
    ) { preview ->
        val userId = preview.user?.id ?: return@PagedUserColumn
        CreatorProfileCard(
            profile = preview.toCreatorProfile(),
            onToggleFollow = { followed -> onToggleFollow(userId, followed) },
            onClick = { onOpenUser(userId) },
        )
    }
}
