package com.pixiv.reader.feature.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.ui.theme.ViewerScrim
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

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
    private val last = (pageCount - 1).coerceAtLeast(0)

    val currentPage by derivedStateOf {
        when {
            !ready -> saved.intValue
            !seamless -> pager.currentPage
            else -> {
                // 长短图混排时，用视口中心选页，顶部仅露出一角的上一张不计为当前页。
                val layout = strip.layoutInfo
                val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
                layout.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index
                    ?: strip.firstVisibleItemIndex
            }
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
        snapshotFlow { settledPage }.collect { page -> if (page != null) saved.intValue = page }
    }

    private suspend fun scrollTo(page: Int, animate: Boolean) {
        when {
            seamless && animate -> strip.animateScrollToItem(page)
            seamless -> strip.scrollToItem(page)
            animate -> pager.animateScrollToPage(page)
            else -> pager.scrollToPage(page)
        }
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
    val start = saved.intValue.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    val pager = rememberPagerState(initialPage = start) { pageCount.coerceAtLeast(1) }
    val strip = rememberLazyListState(initialFirstVisibleItemIndex = start)
    val scope = rememberCoroutineScope()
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
    Box(modifier.fillMaxSize().background(ViewerScrim.copy(alpha = pull.scrimAlpha))) {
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
