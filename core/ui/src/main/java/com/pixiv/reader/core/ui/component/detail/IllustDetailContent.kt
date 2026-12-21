package com.pixiv.reader.core.ui.component.detail

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.ugoira.UgoiraState
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.grid.cardCoverUrl
import com.pixiv.reader.core.ui.component.grid.rememberWaterfallGridCells
import com.pixiv.reader.core.ui.component.list.LazyStaggeredGridPrefetchEffect
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import kotlinx.coroutines.launch
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.ImageSearch
import com.pixiv.reader.core.common.parse.ImageReverseSearch
import com.pixiv.reader.core.ui.theme.Spacing

/** 收藏心形弹跳动效 + 成功触觉；[targetKey] 切换时重置旧态防跨作品误播。 */
@Composable
fun rememberFavoriteBounceScale(targetKey: Any?, isBookmarked: Boolean): Float {
    val bounce = remember { Animatable(1f) }
    var wasBookmarked by remember(targetKey) { mutableStateOf(isBookmarked) }
    val haptic = rememberHapticCue()
    LaunchedEffect(isBookmarked) {
        val becameBookmarked = isBookmarked && !wasBookmarked
        wasBookmarked = isBookmarked
        if (becameBookmarked) {
            haptic(PixivHaptics.HapticCue.SUCCESS)
            bounce.snapTo(0.6f)
            bounce.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            )
        }
    }
    return bounce.value
}

/** 通用以图搜图菜单项（SauceNAO / Ascii2D），供作品详情与全屏查看器复用。 */
@Composable
fun ReverseSearchMenuItems(
    imageUrl: String?,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
) {
    if (imageUrl.isNullOrBlank()) return
    val context = LocalContext.current
    val items = listOf(
        R.string.menu_search_saucenao to ImageReverseSearch.saucenaoUrl(imageUrl),
        R.string.menu_search_ascii2d to ImageReverseSearch.ascii2dUrl(imageUrl),
    )
    items.forEach { (labelRes, targetUrl) ->
        DropdownMenuItem(
            enabled = enabled,
            text = { Text(stringResource(labelRes)) },
            leadingIcon = { Icon(Icons.Filled.ImageSearch, contentDescription = null) },
            onClick = {
                onDismiss()
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                }
            },
        )
    }
}

@Composable
fun defaultIllustDetailStrings(): IllustDetailStrings = IllustDetailStrings(
    loadRetry = stringResource(R.string.detail_load_retry),
    fullscreen = stringResource(R.string.detail_action_fullscreen),
    statView = stringResource(R.string.detail_stat_view),
    statBookmark = stringResource(R.string.detail_stat_bookmark),
    statPages = stringResource(R.string.detail_stat_pages),
    expand = stringResource(R.string.detail_expand),
    collapse = stringResource(R.string.detail_collapse),
    follow = stringResource(R.string.follow),
    followed = stringResource(R.string.following),
    related = stringResource(R.string.detail_section_related),
    bookmark = stringResource(R.string.action_bookmark),
    bookmarked = stringResource(R.string.detail_bookmarked),
    download = stringResource(R.string.action_download),
    comments = stringResource(R.string.detail_comments),
)

/** core:ui 不依赖 feature 资源，默认经 [defaultIllustDetailStrings] 提供文案，也可由调用方覆写。 */
data class IllustDetailStrings(
    val loadRetry: String,
    val fullscreen: String,
    val statView: String,
    val statBookmark: String,
    val statPages: String,
    val expand: String,
    val collapse: String,
    val follow: String,
    val followed: String,
    val related: String,
    val bookmark: String,
    val bookmarked: String,
    val download: String,
    val comments: String,
)

class IllustDetailPagingState internal constructor(
    internal val pagerState: PagerState,
    internal val gridState: LazyStaggeredGridState,
) {
    val currentPage: Int get() = pagerState.currentPage

    fun jumpToPage(page: Int) {
        if (page !in 0 until pagerState.pageCount) return
        pagerState.requestScrollToPage(page)
        if (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset != 0) {
            gridState.requestScrollToItem(0)
        }
    }
}

@Composable
fun rememberIllustDetailPagingState(pageCount: Int): IllustDetailPagingState {
    val pagerState = rememberPagerState(pageCount = { pageCount.coerceAtLeast(1) })
    val gridState = rememberLazyStaggeredGridState()
    return remember(pagerState, gridState) { IllustDetailPagingState(pagerState, gridState) }
}

/**
 * 传入 [seed] 时即使 [pages] 为空也先渲染 pager 占位，确保 hero 共享元素自进入详情起由单一容器独占；
 * 需同时传 [heroIllustId] 在 [illust] 到达前锚定共享元素 key。
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IllustDetailContent(
    illust: Illust?,
    pages: List<IllustPageInfo>,
    ugoiraState: UgoiraState,
    relatedItems: List<Illust>,
    strings: IllustDetailStrings = defaultIllustDetailStrings(),
    onPageChange: (Int) -> Unit = {},
    onOpenViewer: (Int) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    isAuthorFollowed: Boolean,
    isAuthorFollowing: Boolean,
    onToggleFollowAuthor: () -> Unit,
    isBookmarked: Boolean,
    isBookmarking: Boolean,
    onToggleBookmark: () -> Unit,
    onBookmarkLongClick: (() -> Unit)? = null,
    onDownload: () -> Unit,
    onOpenComments: () -> Unit,
    expandableIntro: Boolean = true,
    showActionRow: Boolean = true,
    modifier: Modifier = Modifier,
    onOpenNovel: (Long) -> Unit = {},
    seed: HeroSeed? = null,
    heroIllustId: Long? = null,
    bottomContentPadding: Dp = 0.dp,
    relatedIsLoading: Boolean = false,
    relatedIsLoadingMore: Boolean = false,
    relatedHasMore: Boolean = false,
    relatedError: String? = null,
    onLoadMoreRelated: () -> Unit = {},
    onRetryRelated: () -> Unit = {},
    onToggleRelatedFavorite: ((Long, Boolean) -> Unit)? = null,
    onOpenBookmarkUsers: (() -> Unit)? = null,
    pagingState: IllustDetailPagingState? = null,
) {
    val currentIllustId = illust?.id ?: heroIllustId ?: 0L
    val contentFilter = LocalContentFilter.current
    // 过滤当前作品自身与全局内容过滤规则（R-18 / AI），防止后端偶发回传同 ID 导致 SharedTransition 同 key 冲突
    val filteredRelated = remember(relatedItems, currentIllustId, contentFilter) {
        relatedItems.filter { item ->
            (currentIllustId <= 0L || item.id != currentIllustId) && contentFilter.accepts(item)
        }
    }
    // rememberSaveable 保留导航往返后的展开态，保证从相关作品返回时 Hero 仍能精准落回原卡片
    var relatedExpanded by rememberSaveable(currentIllustId) { mutableStateOf(false) }
    val canShowRelated = illust != null || filteredRelated.isNotEmpty()
    val hasPager = pages.isNotEmpty() || seed != null
    val latestCanShowRelated by rememberUpdatedState(canShowRelated)
    val latestHasPager by rememberUpdatedState(hasPager)

    val gridState = pagingState?.gridState ?: rememberLazyStaggeredGridState()
    val scope = rememberCoroutineScope()
    val haptic = rememberHapticCue()
    val motionScheme = MaterialTheme.motionScheme
    val density = LocalDensity.current

    val thresholdPx = with(density) { RelatedPullThreshold.toPx() }
    val maxPullPx = with(density) { RelatedPullMax.toPx() }
    val minDragForFlingPx = with(density) { RelatedMinFlingDrag.toPx() }
    val flingVelocityThresholdPx = with(density) { RelatedFlingVelocity.toPx() }

    val gateState = remember(currentIllustId, thresholdPx) {
        RelatedPullUpGateState(
            thresholdPx = thresholdPx,
            maxPullPx = maxPullPx,
            minDragForFlingPx = minDragForFlingPx,
            flingVelocityThresholdPx = flingVelocityThresholdPx,
        )
    }
    val visualPullPx = remember(currentIllustId) {
        Animatable(0f).apply { updateBounds(lowerBound = 0f) }
    }
    var wasReady by remember(currentIllustId) { mutableStateOf(false) }

    fun expandRelated(autoScroll: Boolean) {
        if (relatedExpanded) return
        relatedExpanded = true
        wasReady = false
        gateState.resetPull()
        scope.launch { visualPullPx.snapTo(0f) }
        if (autoScroll) {
            scope.launch {
                // 等一帧让相关作品头与瀑布流进入布局，再把分区头平滑带入视口
                withFrameNanos { }
                val headerIndex = if (latestHasPager) 2 else 1
                gridState.animateScrollToItem(index = headerIndex)
            }
        }
    }

    val pullUpConnection = remember(currentIllustId, gateState) {
        object : NestedScrollConnection {
            fun applyPullConsumed(consumedY: Float): Offset {
                if (consumedY == 0f) return Offset.Zero
                scope.launch { visualPullPx.snapTo(gateState.pullPx) }
                val nowReady = gateState.isReady
                if (nowReady && !wasReady) haptic(PixivHaptics.HapticCue.TOGGLE)
                wasReady = nowReady
                return Offset(0f, consumedY)
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (relatedExpanded || !latestCanShowRelated || source != NestedScrollSource.UserInput) {
                    return Offset.Zero
                }
                if (gateState.pullPx <= 0f) return Offset.Zero
                val consumedY = if (available.y > 0f) {
                    gateState.onPullBack(available.y)
                } else {
                    gateState.onOverscrollUp(available.y, atBottom = !gridState.canScrollForward)
                }
                return applyPullConsumed(consumedY)
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (relatedExpanded || !latestCanShowRelated || source != NestedScrollSource.UserInput) {
                    return Offset.Zero
                }
                if (consumed.y < -0.5f) {
                    gateState.onListScrolledForward()
                    wasReady = false
                    if (visualPullPx.value > 0f) scope.launch { visualPullPx.snapTo(0f) }
                    return Offset.Zero
                }
                return applyPullConsumed(gateState.onOverscrollUp(available.y, atBottom = !gridState.canScrollForward))
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (relatedExpanded || !latestCanShowRelated) return Velocity.Zero
                val hadPull = gateState.pullPx > 0f
                val unlocked = gateState.onRelease(available.y)
                wasReady = false
                if (unlocked) {
                    haptic(PixivHaptics.HapticCue.SUCCESS)
                    expandRelated(autoScroll = true)
                    return available
                }
                if (hadPull) {
                    gateState.resetPull()
                    scope.launch {
                        visualPullPx.animateTo(
                            0f,
                            spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        )
                    }
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                gateState.resetPull()
                wasReady = false
                return Velocity.Zero
            }
        }
    }

    // 仅展开瀑布流后开启触底预取，未展开前不主动拉取后续分页
    LazyStaggeredGridPrefetchEffect(
        state = gridState,
        itemCount = if (relatedExpanded) filteredRelated.size else 0,
        hasMore = relatedExpanded && relatedHasMore,
        isLoadingMore = relatedIsLoadingMore,
        error = relatedError,
        onLoadMore = onLoadMoreRelated,
        headerCount = (if (hasPager) 1 else 0) + 2,
    )

    val navBarInsetBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val safePullPx = visualPullPx.value.coerceAtLeast(0f)
    val pullProgress = if (thresholdPx > 0f) (safePullPx / thresholdPx).coerceIn(0f, 1f) else 0f
    val dampedLiftDp = with(density) { (safePullPx * 0.16f).toDp() }.coerceAtMost(14.dp)

    LazyVerticalStaggeredGrid(
        state = gridState,
        columns = rememberWaterfallGridCells(RelatedGridMinColumnWidth),
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(pullUpConnection),
        contentPadding = PaddingValues(
            start = Spacing.md,
            end = Spacing.md,
            bottom = bottomContentPadding + navBarInsetBottom + Spacing.md,
        ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalItemSpacing = Spacing.sm,
    ) {
        // 持有 seed 时即渲染 pager，保证 hero 元素全程由同一容器独占；fullBleed 抵消列表左右边距保持贴边全宽
        if (hasPager) {
            item(key = "pager", span = StaggeredGridItemSpan.FullLine, contentType = "pager") {
                Box(modifier = Modifier.fillMaxWidth().fullBleed(Spacing.md)) {
                    val displayConfig = LocalIllustDisplayConfig.current
                    IllustPagePager(
                        pages = pages,
                        ugoiraState = ugoiraState,
                        onPageChange = onPageChange,
                        onOpenViewer = onOpenViewer,
                        strings = strings,
                        illustId = illust?.id ?: heroIllustId,
                        placeholderUrl = illust?.cardCoverUrl(displayConfig.thumbQuality),
                        // 用 illust 宽高兜底首页比例，避免 pages 补齐尺寸前落到 1.5f 导致接棒跳变
                        fallbackRatio = illust
                            ?.takeIf { it.width > 0 && it.height > 0 }
                            ?.let { it.width.toFloat() / it.height.toFloat() },
                        seed = seed,
                        state = pagingState?.pagerState,
                        onDoubleTapFavorite = if (illust != null && displayConfig.doubleTapBookmark) {
                            { if (!isBookmarked && !isBookmarking) onToggleBookmark() }
                        } else {
                            null
                        },
                    )
                }
            }
        }
        item(key = "info", span = StaggeredGridItemSpan.FullLine, contentType = "info") {
            Box(modifier = Modifier.fillMaxWidth().fullBleed(Spacing.md)) {
                if (illust == null) {
                    IllustInfoSkeleton()
                } else {
                    IllustInfoSection(
                        illust = illust,
                        strings = strings,
                        onOpenUser = onOpenUser,
                        onOpenIllust = onOpenIllust,
                        onSearchTag = onSearchTag,
                        onOpenViewer = onOpenViewer,
                        isAuthorFollowed = isAuthorFollowed,
                        isAuthorFollowing = isAuthorFollowing,
                        onToggleFollowAuthor = onToggleFollowAuthor,
                        isBookmarked = isBookmarked,
                        isBookmarking = isBookmarking,
                        onToggleBookmark = onToggleBookmark,
                        onBookmarkLongClick = onBookmarkLongClick,
                        onDownload = onDownload,
                        onOpenComments = onOpenComments,
                        expandableIntro = expandableIntro,
                        showActionRow = showActionRow,
                        onOpenNovel = onOpenNovel,
                        onOpenBookmarkUsers = onOpenBookmarkUsers,
                    )
                }
            }
        }
        if (canShowRelated) {
            if (!relatedExpanded) {
                item(key = "related_gate", span = StaggeredGridItemSpan.FullLine, contentType = "related_gate") {
                    RelatedPullUpCard(
                        pullProgress = pullProgress,
                        ready = pullProgress >= 1f,
                        dampedLiftDp = dampedLiftDp,
                        onExpand = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            expandRelated(autoScroll = true)
                        },
                    )
                }
            } else {
                item(key = "related_header", span = StaggeredGridItemSpan.FullLine, contentType = "related_header") {
                    RelatedSectionHeader(
                        title = strings.related,
                        onCollapse = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            relatedExpanded = false
                        },
                    )
                }
                when {
                    relatedIsLoading && filteredRelated.isEmpty() -> {
                        item(
                            key = "related_skeleton",
                            span = StaggeredGridItemSpan.FullLine,
                            contentType = "related_skeleton",
                        ) {
                            RelatedWaterfallSkeleton()
                        }
                    }

                    relatedError != null && filteredRelated.isEmpty() -> {
                        item(
                            key = "related_error",
                            span = StaggeredGridItemSpan.FullLine,
                            contentType = "related_error",
                        ) {
                            ErrorBox(
                                message = relatedError,
                                onRetry = onRetryRelated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Spacing.xl),
                            )
                        }
                    }

                    filteredRelated.isEmpty() -> {
                        item(
                            key = "related_empty",
                            span = StaggeredGridItemSpan.FullLine,
                            contentType = "related_empty",
                        ) {
                            val hiddenByFilter = relatedItems.isNotEmpty() && contentFilter.isActive
                            EmptyBox(
                                text = stringResource(
                                    if (hiddenByFilter) R.string.content_filtered_empty else R.string.detail_related_empty,
                                ),
                                hint = if (hiddenByFilter) {
                                    stringResource(R.string.content_filtered_count_hint, relatedItems.size)
                                } else {
                                    null
                                },
                                actionLabel = if (relatedHasMore) stringResource(R.string.load_more) else null,
                                onAction = if (relatedHasMore) onLoadMoreRelated else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Spacing.xl),
                            )
                        }
                    }

                    else -> {
                        items(
                            items = filteredRelated,
                            key = { it.id },
                            contentType = { if (it.isGif()) "ugoira" else "illust" },
                        ) { related ->
                            IllustCard(
                                illust = related,
                                onClick = { onOpenIllust(related.id) },
                                browseItems = { filteredRelated },
                                onToggleFavorite = onToggleRelatedFavorite?.let { cb ->
                                    { fav -> cb(related.id, fav) }
                                },
                                onOpenAuthor = { related.user?.id?.let(onOpenUser) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(
                                        fadeInSpec = motionScheme.fastEffectsSpec(),
                                        placementSpec = motionScheme.fastSpatialSpec(),
                                    ),
                            )
                        }
                        loadMoreFooter(
                            hasMore = relatedHasMore,
                            isLoadingMore = relatedIsLoadingMore,
                            onLoadMore = onLoadMoreRelated,
                            span = StaggeredGridItemSpan.FullLine,
                            error = relatedError,
                        )
                    }
                }
            }
        }
    }
}

private val RelatedGridMinColumnWidth = 160.dp
private val RelatedPullThreshold = 64.dp
private val RelatedPullMax = 96.dp
private val RelatedMinFlingDrag = 20.dp
private val RelatedFlingVelocity = 420.dp

/**
 * 抵消外层 LazyVerticalStaggeredGrid 的水平 contentPadding，使头图 Pager 与简介分隔线贴边全宽，
 * 同时下方瀑布流卡片保持与 IllustWaterfallGrid 一致的左右边距和列间距。
 */
private fun Modifier.fullBleed(horizontalPadding: Dp): Modifier = layout { measurable, constraints ->
    val padPx = horizontalPadding.roundToPx()
    val extraPx = padPx * 2
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = (constraints.minWidth + extraPx).coerceAtLeast(0),
            maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extraPx else constraints.maxWidth,
        ),
    )
    layout(constraints.maxWidth, placeable.height) {
        placeable.place(x = -padPx, y = 0)
    }
}
