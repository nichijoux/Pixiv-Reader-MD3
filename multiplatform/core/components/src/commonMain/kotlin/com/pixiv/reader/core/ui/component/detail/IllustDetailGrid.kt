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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.grid.rememberWaterfallGridCells
import com.pixiv.reader.core.ui.component.layout.LocalDetailPaneColor
import com.pixiv.reader.core.ui.component.list.LazyStaggeredGridPrefetchEffect
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import kotlinx.coroutines.launch
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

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

@Composable
fun defaultIllustDetailStrings(): IllustDetailStrings = IllustDetailStrings(
    loadRetry = stringResource(Res.string.detail_load_retry),
    fullscreen = stringResource(Res.string.detail_action_fullscreen),
    statView = stringResource(Res.string.detail_stat_view),
    statBookmark = stringResource(Res.string.detail_stat_bookmark),
    statPages = stringResource(Res.string.detail_stat_pages),
    expand = stringResource(Res.string.detail_expand),
    collapse = stringResource(Res.string.detail_collapse),
    follow = stringResource(Res.string.follow),
    followed = stringResource(Res.string.following),
    related = stringResource(Res.string.detail_section_related),
    bookmark = stringResource(Res.string.action_bookmark),
    bookmarked = stringResource(Res.string.detail_bookmarked),
    download = stringResource(Res.string.action_download),
    comments = stringResource(Res.string.detail_comments),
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

/** 右侧栏和全屏页共用网格、上拉阻尼与分页，图片加载和数据映射由宿主提供。 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> IllustDetailGrid(
    currentIllustId: Long,
    strings: IllustDetailStrings,
    hasPager: Boolean,
    canShowRelated: Boolean,
    filteredRelated: List<T>,
    hiddenCount: Int,
    relatedId: (T) -> Long,
    animated: (T) -> Boolean,
    relatedIsLoading: Boolean,
    relatedIsLoadingMore: Boolean,
    relatedHasMore: Boolean,
    relatedError: String?,
    onLoadMoreRelated: () -> Unit,
    onRetryRelated: () -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    bottomContentPadding: Dp = 0.dp,
    pager: @Composable () -> Unit,
    info: @Composable () -> Unit,
    card: @Composable (T, Modifier) -> Unit,
) {
    // rememberSaveable 保留导航往返后的展开态，保证从相关作品返回时 Hero 仍能精准落回原卡片
    var relatedExpanded by rememberSaveable(currentIllustId) { mutableStateOf(false) }
    val latestCanShowRelated by rememberUpdatedState(canShowRelated)
    val latestHasPager by rememberUpdatedState(hasPager)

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
        // 双栏保留网格边距，再补到与标题对齐。种子、真图和翻页底色共用圆角。
        if (hasPager) {
            item(key = "pager", span = StaggeredGridItemSpan.FullLine, contentType = "pager") {
                val frame = if (LocalDetailPaneColor.current.isSpecified) {
                    Modifier.padding(horizontal = Spacing.lg - Spacing.md)
                        .padding(top = Spacing.lg, bottom = Spacing.xsPlus)
                        .clip(AppShapes.cardLarge)
                } else Modifier.fullBleed(Spacing.md)
                Box(modifier = Modifier.fillMaxWidth().then(frame)) {
                    pager()
                }
            }
        }
        item(key = "info", span = StaggeredGridItemSpan.FullLine, contentType = "info") {
            Box(modifier = Modifier.fillMaxWidth().fullBleed(Spacing.md)) {
                info()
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
                            val hiddenByFilter = hiddenCount > 0
                            EmptyBox(
                                text = stringResource(
                                    if (hiddenByFilter) Res.string.content_filtered_empty else Res.string.detail_related_empty,
                                ),
                                hint = if (hiddenByFilter) {
                                    stringResource(Res.string.content_filtered_count_hint, hiddenCount)
                                } else {
                                    null
                                },
                                actionLabel = if (relatedHasMore) stringResource(Res.string.load_more) else null,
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
                            key = { relatedId(it) },
                            contentType = { if (animated(it)) "ugoira" else "illust" },
                        ) { related ->
                            card(
                                related,
                                Modifier.fillMaxWidth().animateItem(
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
