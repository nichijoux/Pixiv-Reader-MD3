package com.pixiv.reader.core.ui.component.detail

import android.annotation.SuppressLint
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.ModeComment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.ugoira.UgoiraState
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.card.StatMetricItem
import com.pixiv.reader.core.ui.component.card.TagChip
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.grid.cardCoverUrl
import com.pixiv.reader.core.ui.component.grid.rememberWaterfallGridCells
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.component.image.UgoiraPlayer
import com.pixiv.reader.core.ui.component.input.FollowPillButton
import com.pixiv.reader.core.ui.component.input.VerticalActionButton
import com.pixiv.reader.core.ui.component.list.LazyStaggeredGridPrefetchEffect
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import kotlinx.coroutines.launch
import com.pixiv.reader.core.ui.component.text.CaptionExpandToggle
import com.pixiv.reader.core.ui.component.text.CaptionTranslateBlock
import com.pixiv.reader.core.ui.component.text.HtmlCaptionText
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.ImageSearch
import com.pixiv.reader.core.common.parse.ImageReverseSearch
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.extendedColors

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
    bookmark = stringResource(R.string.detail_bookmark),
    bookmarked = stringResource(R.string.detail_bookmarked),
    download = stringResource(R.string.detail_download),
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
                    IllustPagePager(
                        pages = pages,
                        ugoiraState = ugoiraState,
                        onPageChange = onPageChange,
                        onOpenViewer = onOpenViewer,
                        strings = strings,
                        illustId = illust?.id ?: heroIllustId,
                        placeholderUrl = illust?.cardCoverUrl(LocalIllustDisplayConfig.current.thumbQuality),
                        // 用 illust 宽高兜底首页比例，避免 pages 补齐尺寸前落到 1.5f 导致接棒跳变
                        fallbackRatio = illust
                            ?.takeIf { it.width > 0 && it.height > 0 }
                            ?.let { it.width.toFloat() / it.height.toFloat() },
                        seed = seed,
                        state = pagingState?.pagerState,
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
                                onClick = {
                                    IllustBrowseSessionStore.publish(filteredRelated, related.id)
                                    onOpenIllust(related.id)
                                },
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

/**
 * 多 P 大图 Pager：仅换页时用弹簧吸附高度，同页比例修正（原图就绪/hero 接棒）直接落地以防二次跳动；
 * 占位态（`pages` 为空但有 [seed]）在同一 hero 容器内渲染种子封面，避免 loading/content 互斥子树重播 morph 动画。
 */
private sealed interface PageImageState {
    data object Loading : PageImageState

    data class Loaded(val ratio: Float?) : PageImageState

    data object Failed : PageImageState
}

/** 已有可见预览图（Hero 种子或首页 medium 垫底图已就绪）时静默升级大图，不再叠加居中加载符打断画面。 */
internal fun shouldShowPageLoadingIndicator(
    placeholderOnly: Boolean,
    isPageImageLoading: Boolean,
    hasVisiblePreview: Boolean,
    isUgoiraLoading: Boolean,
): Boolean = !placeholderOnly && isPageImageLoading && !hasVisiblePreview && !isUgoiraLoading

@SuppressLint("UnusedBoxWithConstraintsScope")
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IllustPagePager(
    pages: List<IllustPageInfo>,
    onPageChange: (Int) -> Unit,
    onOpenViewer: (Int) -> Unit,
    ugoiraState: UgoiraState = UgoiraState.Idle,
    strings: IllustDetailStrings,
    illustId: Long? = null,
    placeholderUrl: String? = null,
    fallbackRatio: Float? = null,
    seed: HeroSeed? = null,
    state: PagerState? = null,
) {
    val context = LocalContext.current
    val useOriginalDetail = LocalIllustDisplayConfig.current.shouldUseOriginalDetail()
    fun pageImageUrl(page: IllustPageInfo?): String? = if (useOriginalDetail) {
        page?.originalUrl ?: page?.displayUrl
    } else {
        page?.displayUrl
    }
    val placeholderOnly = pages.isEmpty() && seed != null
    val placeholderRatio = seed?.aspectRatio ?: fallbackRatio ?: 1.5f
    val pagerState = state ?: rememberPagerState(
        pageCount = { if (pages.isEmpty() && seed != null) 1 else pages.size },
    )
    val currentPage = pagerState.currentPage
    LaunchedEffect(currentPage) { onPageChange(currentPage) }

    val page0PreviewUrl = placeholderUrl?.takeIf { it.isNotBlank() }
        ?: seed?.coverUrl?.takeIf { it.isNotBlank() }
    var page0PreviewLoaded by remember(page0PreviewUrl) { mutableStateOf(false) }
    val hasSeedPreview = !seed?.coverUrl.isNullOrBlank()
    val hasVisiblePreview = currentPage == 0 && (page0PreviewLoaded || hasSeedPreview)

    val current = pages.getOrNull(currentPage)
    val currentImageUrl = pageImageUrl(current)
    // 必须以 URL 为 key 同步重置状态，不可用 LaunchedEffect：Coil 内存命中走 Main.immediate 同步触发
    // onSuccess，若后续被 LaunchedEffect 覆盖回 Loading 会导致预加载页转圈永挂
    var imageState by remember(currentImageUrl) { mutableStateOf<PageImageState>(PageImageState.Loading) }
    var retryKey by remember(currentImageUrl) { mutableIntStateOf(0) }
    fun retry() {
        imageState = PageImageState.Loading
        retryKey++
    }

    val imageRatio = (imageState as? PageImageState.Loaded)?.ratio
    val webRatio = current
        ?.takeIf { it.width > 0 && it.height > 0 }
        ?.let { it.width.toFloat() / it.height.toFloat() }
    val effectiveRatio = if (placeholderOnly) {
        placeholderRatio
    } else {
        imageRatio ?: webRatio ?: fallbackRatio ?: 1.5f
    }
    // 整页大图未就绪前维持 surface 底色避免 Hero 接棒与加载期闪黑边，就绪后切黑底压 letterbox
    val containerColor = if (placeholderOnly || imageState is PageImageState.Loading) {
        MaterialTheme.colorScheme.surface
    } else {
        Color.Black
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(containerColor),
    ) {
        val targetHeight = if (effectiveRatio > 0f) maxWidth / effectiveRatio else 400.dp
        // LaunchedEffect 非组合上下文，须在组合期提前捕获 motionScheme
        val heightSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Dp>()
        val heightAnim = remember { Animatable(targetHeight, Dp.VectorConverter) }
        var heightSettled by remember { mutableStateOf(false) }
        var lastPageForHeight by remember { mutableIntStateOf(currentPage) }
        LaunchedEffect(currentPage, targetHeight) {
            val firstComposition = !heightSettled
            val pageChanged = !firstComposition && lastPageForHeight != currentPage
            // 先落标记再启动动画，防止动画被打断重入时重复判定为换页
            heightSettled = true
            lastPageForHeight = currentPage
            when {
                firstComposition -> heightAnim.snapTo(targetHeight)
                pageChanged -> heightAnim.animateTo(targetHeight, heightSpec)
                else -> heightAnim.snapTo(targetHeight)
            }
        }
        val pagerMaxWidth = maxWidth
        val heroModifier = if (illustId != null) {
            Modifier.heroBoundsModifier(illustCoverKey(illustId))
        } else {
            Modifier
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightAnim.value)
                .then(heroModifier),
        ) {
            val previewRequest = remember(context, page0PreviewUrl) {
                page0PreviewUrl?.let {
                    ImageRequest.Builder(context)
                        .data(it)
                        .precision(Precision.INEXACT)
                        .build()
                }
            }
            @Composable
            fun PreviewUnderlay() {
                if (previewRequest != null) {
                    AsyncImage(
                        model = previewRequest,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                        onSuccess = { page0PreviewLoaded = true },
                    )
                }
            }
            // 占位态 pages 为空，跳过 HorizontalPager 防索引越界，在同一 hero 容器内直接展示种子
            if (placeholderOnly) {
                PreviewUnderlay()
            } else {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize(),
                ) { index ->
                    val p = pages[index]
                    val targetUrl = pageImageUrl(p)
                    if (index == currentPage) {
                        Box {
                            // 仅第 1 页用已缓存的 medium 封面垫底，大图就绪前无空窗且避免多 P 后续页闪出封面图
                            if (index == 0) PreviewUnderlay()
                            val displayRequest = remember(context, targetUrl) {
                                ImageRequest.Builder(context)
                                    .data(targetUrl)
                                    .precision(Precision.INEXACT)
                                    .build()
                            }
                            // 自增 retryKey 强制重建 AsyncImage 重新发起请求
                            key(retryKey) {
                                AsyncImage(
                                    model = displayRequest,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit,
                                    onSuccess = { res ->
                                        val d = res.result.drawable
                                        val ratio = if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
                                            d.intrinsicWidth.toFloat() / d.intrinsicHeight.toFloat()
                                        } else {
                                            null
                                        }
                                        imageState = PageImageState.Loaded(ratio)
                                    },
                                    onError = {
                                        imageState = PageImageState.Failed
                                    },
                                )
                            }
                            // 动图封面失败不拦截播放，帧就绪后照常覆盖显示
                            if (imageState is PageImageState.Failed && ugoiraState !is UgoiraState.Ready) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(ImageScrim)
                                        .clickable { retry() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            imageVector = Icons.Filled.Refresh,
                                            contentDescription = strings.loadRetry,
                                            tint = Color.White,
                                            modifier = Modifier.size(Sizes.s28),
                                        )
                                        Text(
                                            text = strings.loadRetry,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            modifier = Modifier.padding(top = Spacing.xsPlus),
                                        )
                                    }
                                }
                            }
                            if (index == 0) {
                                when (ugoiraState) {
                                    is UgoiraState.Ready -> {
                                        val maxDecodeSize =
                                            with(LocalDensity.current) { pagerMaxWidth.roundToPx() }
                                        UgoiraPlayer(
                                            frames = ugoiraState.frames,
                                            modifier = Modifier.fillMaxSize(),
                                            maxDecodeSize = maxDecodeSize,
                                            contentScale = ContentScale.Fit,
                                        )
                                    }

                                    is UgoiraState.Loading -> {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(ImageScrim),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                            ) {
                                                LoadingIndicator(color = Color.White)
                                                Text(
                                                    text = "${(ugoiraState.progress * 100).toInt()}%",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.White,
                                                )
                                            }
                                        }
                                    }

                                    UgoiraState.Idle, UgoiraState.Failed -> Unit
                                }
                            }
                        }
                    } else {
                        PixivImage(
                            url = targetUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
            }
            if (!placeholderOnly) {
                if (shouldShowPageLoadingIndicator(
                        placeholderOnly = placeholderOnly,
                        isPageImageLoading = imageState is PageImageState.Loading,
                        hasVisiblePreview = hasVisiblePreview,
                        isUgoiraLoading = currentPage == 0 && ugoiraState is UgoiraState.Loading,
                    )
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        LoadingIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                // 外层 48dp 隐形热区满足 M3 最小触控目标，内层保持 32dp 视觉按钮
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(start = Spacing.sm, end = 0.dp, bottom = 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .height(Sizes.s32)
                            .clip(AppShapes.card)
                            .background(ImageScrim)
                            .padding(horizontal = Spacing.md),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${pages.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                    }
                    val fullscreenInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(Sizes.s48)
                            .clickable(
                                role = Role.Button,
                                interactionSource = fullscreenInteraction,
                                indication = null,
                            ) { onOpenViewer(pagerState.currentPage) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(Sizes.s32)
                                .clip(AppShapes.card)
                                .background(ImageScrim)
                                .indication(fullscreenInteraction, ripple(bounded = true, color = Color.White)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fullscreen,
                                contentDescription = strings.fullscreen,
                                tint = Color.White,
                                modifier = Modifier.size(Sizes.s18),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IllustInfoSection(
    illust: Illust?,
    strings: IllustDetailStrings,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenViewer: (Int) -> Unit,
    isAuthorFollowed: Boolean,
    isAuthorFollowing: Boolean,
    onToggleFollowAuthor: () -> Unit,
    isBookmarked: Boolean,
    isBookmarking: Boolean,
    onToggleBookmark: () -> Unit,
    onDownload: () -> Unit,
    onOpenComments: () -> Unit,
    expandableIntro: Boolean,
    showActionRow: Boolean = true,
    onOpenIllust: (Long) -> Unit = {},
    onOpenNovel: (Long) -> Unit = {},
    onOpenBookmarkUsers: (() -> Unit)? = null,
) {
    if (illust == null) return
    Column(modifier = Modifier.padding(horizontal = Spacing.lg, vertical = 18.dp)) {
        Text(
            text = illust.title.orEmpty(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        val authorId = illust.user?.id
        Row(
            modifier = Modifier
                .padding(top = Spacing.mdPlus)
                .clip(AppShapes.cardSmall)
                .clickable(enabled = authorId != null) { authorId?.let(onOpenUser) }
                .padding(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
        ) {
            UserAvatar(
                name = illust.user?.name,
                avatarUrl = illust.user?.profile_image_urls?.best(),
                modifier = Modifier.size(Sizes.s40),
            )
            Text(
                text = illust.user?.name.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            FollowPillButton(
                isFollowed = isAuthorFollowed,
                enabled = !isAuthorFollowing,
                onClick = onToggleFollowAuthor,
                compact = true,
                followText = strings.follow,
                followedText = strings.followed,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            StatMetricItem(
                icon = Icons.Filled.Visibility,
                value = formatCount((illust.total_view ?: 0).toLong()),
                label = strings.statView,
                modifier = Modifier.weight(1f),
                accent = SettingAccentBlue,
            )
            StatMetricItem(
                icon = Icons.Filled.Favorite,
                value = formatCount((illust.total_bookmarks ?: 0).toLong()),
                label = strings.statBookmark,
                modifier = Modifier.weight(1f),
                accent = SettingAccentPink,
                onClick = onOpenBookmarkUsers?.takeIf { (illust.total_bookmarks ?: 0) > 0 },
            )
            StatMetricItem(
                icon = Icons.Filled.Collections,
                value = "${illust.page_count}P",
                label = strings.statPages,
                modifier = Modifier.weight(1f),
                accent = SettingAccentAmber,
            )
        }
        val allTags = remember(illust.id, illust.tags) {
            illust.tags.orEmpty().mapNotNull { tag ->
                (tag.displayName ?: tag.name)?.takeIf { it.isNotBlank() }
            }
        }
        var tagsExpanded by rememberSaveable(illust.id) { mutableStateOf(false) }
        val maxCollapsedTags = 8
        val visibleTags = if (tagsExpanded || allTags.size <= maxCollapsedTags) {
            allTags
        } else {
            allTags.take(maxCollapsedTags)
        }
        if (allTags.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.padding(top = Spacing.mdPlus),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
            ) {
                visibleTags.forEach { tagName ->
                    TagChip(
                        text = "#$tagName",
                        onClick = { onSearchTag(tagName) },
                    )
                }
                if (allTags.size > maxCollapsedTags) {
                    TagChip(
                        text = if (tagsExpanded) {
                            strings.collapse
                        } else {
                            stringResource(R.string.detail_tags_more, allTags.size - maxCollapsedTags)
                        },
                        onClick = { tagsExpanded = !tagsExpanded },
                    )
                }
            }
        }
        if (showActionRow) {
            ActionButtonsRow(
                illustId = illust.id,
                isBookmarked = isBookmarked,
                isBookmarking = isBookmarking,
                onToggleBookmark = onToggleBookmark,
                onOpenViewer = { onOpenViewer(0) },
                onDownload = onDownload,
                onOpenComments = onOpenComments,
                strings = strings,
            )
        }
        val caption = illust.caption
        if (!caption.isNullOrBlank()) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            var truncated by remember { mutableStateOf(false) }
            val clamped = expandableIntro && !expanded
            HtmlCaptionText(
                html = caption,
                style = MaterialTheme.typography.bodyMedium.copy(textIndent = TextIndent(firstLine = 2.em)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (clamped) 6 else Int.MAX_VALUE,
                overflow = if (clamped) TextOverflow.Ellipsis else TextOverflow.Clip,
                modifier = Modifier
                    .padding(top = Spacing.mdPlus)
                    .animateContentSize(),
                onTextLayout = { layout: TextLayoutResult ->
                    // 仅截断态检测溢出（展开后 maxLines 为无限，hasVisualOverflow 恒为 false）
                    if (clamped) truncated = layout.hasVisualOverflow
                },
                onOpenIllust = onOpenIllust,
                onOpenNovel = onOpenNovel,
                onOpenUser = onOpenUser,
            )
            CaptionTranslateBlock(
                rawHtml = caption,
                expandToggle = if (expandableIntro && (truncated || expanded)) {
                    CaptionExpandToggle(
                        expanded = expanded,
                        expandLabel = strings.expand,
                        collapseLabel = strings.collapse,
                        onToggle = { expanded = !expanded },
                    )
                } else {
                    null
                },
                modifier = Modifier.padding(top = Spacing.smPlus),
            )
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun ActionButtonsRow(
    illustId: Long,
    isBookmarked: Boolean,
    isBookmarking: Boolean,
    onToggleBookmark: () -> Unit,
    onOpenViewer: () -> Unit,
    onDownload: () -> Unit,
    onOpenComments: () -> Unit,
    strings: IllustDetailStrings,
) {
    val favoriteBounceScale = rememberFavoriteBounceScale(illustId, isBookmarked)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        VerticalActionButton(
            icon = if (isBookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            label = if (isBookmarked) strings.bookmarked else strings.bookmark,
            active = isBookmarked,
            enabled = !isBookmarking,
            onClick = onToggleBookmark,
            modifier = Modifier.weight(1f),
            activeIconTint = MaterialTheme.extendedColors.favorite,
            accent = MaterialTheme.extendedColors.favorite,
            iconModifier = Modifier.graphicsLayer {
                scaleX = favoriteBounceScale
                scaleY = favoriteBounceScale
            },
        )
        VerticalActionButton(
            icon = Icons.Filled.Fullscreen,
            label = strings.fullscreen,
            active = false,
            enabled = true,
            onClick = onOpenViewer,
            modifier = Modifier.weight(1f),
            accent = SettingAccentViolet,
        )
        VerticalActionButton(
            icon = Icons.Filled.Download,
            label = strings.download,
            active = false,
            enabled = true,
            onClick = onDownload,
            modifier = Modifier.weight(1f),
            accent = SettingAccentBlue,
        )
        VerticalActionButton(
            icon = Icons.Filled.ModeComment,
            label = strings.comments,
            active = false,
            enabled = true,
            onClick = onOpenComments,
            modifier = Modifier.weight(1f),
            accent = SettingAccentTeal,
        )
    }
}
