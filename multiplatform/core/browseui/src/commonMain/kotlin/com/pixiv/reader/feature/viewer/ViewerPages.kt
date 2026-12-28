package com.pixiv.reader.feature.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.ui.theme.ViewerScrim
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// 进度条、菜单与下载操作都限定在当前作品内，跨作品翻页仍由外层 Pager 处理。
class ViewerSelection(
    val id: Long,
    val count: Int,
    val animated: Boolean,
    val offline: Boolean,
    private val first: Int = 0,
) {
    val multiple get() = count > 1 && !animated
    val remoteActions get() = !offline && id > 0 && (count > 0 || animated)
    fun wallpaper(available: Boolean) = !offline && !animated && available
    fun page(index: Int): Int? = if (index in 0 until count && first >= 0 && index <= Int.MAX_VALUE - first) {
        first + index
    } else null
}

@Stable
class ViewerPosition internal constructor(
    internal val pager: PagerState,
    internal val strip: LazyListState,
    internal val orientation: ViewerOrientation,
    private val pageCount: Int,
    private val saved: MutableIntState,
    private val scope: CoroutineScope,
) {
    val seamless = orientation == ViewerOrientation.SEAMLESS && pageCount > 1
    private var ready by mutableStateOf(false)
    private val last = pageCount.coerceAtLeast(1) - 1
    private var stripPage by mutableIntStateOf(saved.intValue.coerceIn(0, last))
    private var topIndex = -1
    private var topOffset = -1
    private var previousLayout: LazyListLayoutInfo? = null

    val currentPage by derivedStateOf {
        when {
            !ready -> saved.intValue
            !seamless -> pager.currentPage
            else -> stripPage
        }.coerceIn(0, last)
    }

    val settledPage: Int?
        get() = when {
            !ready -> null
            seamless -> currentPage
            else -> pager.settledPage.coerceIn(0, last)
        }

    internal suspend fun restore() {
        if (pageCount == 0) return
        scrollTo(saved.intValue.coerceIn(0, last), false)
        ready = true
        if (!seamless) {
            snapshotFlow { settledPage }.collect { page -> if (page != null) saved.intValue = page }
            return
        }
        snapshotFlow { strip.layoutInfo }.collect { layout ->
            val items = layout.visibleItemsInfo
            if (items.isEmpty()) return@collect
            val moved = topIndex != strip.firstVisibleItemIndex || topOffset != strip.firstVisibleItemScrollOffset
            // 短尾页缩小时列表会自动向前补齐视口，这种位置变化不应当作用户翻页。
            val before = previousLayout
            val resized = moved && !strip.isScrollInProgress && before != null && (
                before.viewportSize != layout.viewportSize || before.visibleItemsInfo.any { old ->
                    val item = items.getOrNull(old.index - items.first().index)
                    item?.index == old.index && item.size != old.size
                })
            rememberLayout(layout)
            if (moved && !resized) {
                val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
                stripPage = items.firstOrNull { it.offset + it.size > center }?.index ?: items.last().index
                saved.intValue = stripPage.coerceIn(0, last)
            } else if (!strip.isScrollInProgress && items.none { it.index == stripPage }) {
                strip.requestScrollToItem(stripPage.coerceIn(0, last))
            }
        }
    }

    private fun rememberLayout(layout: LazyListLayoutInfo) {
        topIndex = strip.firstVisibleItemIndex
        topOffset = strip.firstVisibleItemScrollOffset
        previousLayout = layout
    }

    private suspend fun scrollTo(page: Int, animate: Boolean) {
        if (seamless) {
            if (animate) strip.animateScrollToItem(page) else strip.scrollToItem(page)
            rememberLayout(strip.layoutInfo)
            stripPage = page
            saved.intValue = page
        } else if (animate) pager.animateScrollToPage(page) else pager.scrollToPage(page)
    }

    fun jump(page: Int, animate: Boolean = false): Boolean {
        if (page !in 0 until pageCount) return false
        if (!animate) saved.intValue = page
        scope.launch { scrollTo(page, animate) }
        return true
    }

    fun step(direction: Int): Boolean = jump(currentPage + direction, animate = true)

    fun tap(x: Float, width: Int, edgePaging: Boolean, barsVisible: Boolean, toggleBars: () -> Unit) {
        val direction = viewerTapDirection(x, width, edgePaging && pageCount > 1)
        if (direction == 0 || barsVisible) toggleBars() else step(direction)
    }
}

internal fun viewerTapDirection(x: Float, width: Int, enabled: Boolean): Int = when {
    !enabled || width <= 0 -> 0
    x < width * 0.28f -> -1
    x > width * 0.72f -> 1
    else -> 0
}

@Composable
fun rememberViewerPosition(
    contentKey: Any,
    initialPage: Int,
    pageCount: Int,
    orientation: ViewerOrientation,
): ViewerPosition {
    // 数据尚未返回时 Pager 只能从 0 开始，保留目标页，直到有效页数到达。
    val saved = rememberSaveable(contentKey, initialPage) { mutableIntStateOf(initialPage) }
    val start = saved.intValue.coerceIn(0, pageCount.coerceAtLeast(1) - 1)
    val pager = rememberPagerState(initialPage = start) { pageCount.coerceAtLeast(1) }
    val strip = rememberLazyListState(initialFirstVisibleItemIndex = start)
    val scope = key(saved, pageCount, orientation) { rememberCoroutineScope() }
    val position = remember(saved, pageCount, orientation, pager, strip) {
        ViewerPosition(pager, strip, orientation, pageCount, saved, scope)
    }
    LaunchedEffect(position) { position.restore() }
    return position
}

@Composable
fun ViewerFrame(
    pull: ViewerPull,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
    chrome: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.fillMaxSize().drawBehind { drawRect(ViewerScrim.copy(alpha = pull.scrimAlpha())) }) {
        Box(Modifier.fillMaxSize().then(pull.modifier), content = content)
        chrome()
    }
}

@Composable
fun ViewerPages(
    position: ViewerPosition,
    zoomed: Boolean,
    strip: @Composable (LazyListState) -> Unit,
    page: @Composable (index: Int, current: Boolean) -> Unit,
) {
    // 预组合相邻图，放大时禁止分页抢走平移手势。
    when {
        position.seamless -> strip(position.strip)
        position.orientation == ViewerOrientation.VERTICAL -> VerticalPager(
            state = position.pager,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
        ) { page(it, it == position.pager.currentPage) }
        else -> HorizontalPager(
            state = position.pager,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
        ) { page(it, it == position.pager.currentPage) }
    }
}
