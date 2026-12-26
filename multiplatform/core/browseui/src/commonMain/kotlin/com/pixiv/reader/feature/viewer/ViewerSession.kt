package com.pixiv.reader.feature.viewer

import androidx.compose.foundation.lazy.LazyListState
import com.pixiv.reader.shared.design.BackHandler
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.config.ViewerOrientation
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import com.pixiv.reader.core.common.media.LocalImagePages
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.model.detailPages
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Work

// 整组无图时进入重试态。个别页缺图时保留原页码，避免下载和尺寸回填错位。
fun List<IllustPageInfo>.resolveViewerPages(previousPages: List<IllustPageInfo>): List<IllustPageInfo> {
    if (none { !it.displayUrl.isNullOrBlank() || !it.originalUrl.isNullOrBlank() }) return emptyList()
    return mapIndexed { index, page ->
        val original = page.originalUrl?.takeIf(String::isNotBlank)
        val display = page.image(preferOriginal = false)
        val previous = previousPages.getOrNull(index)
        when {
            previous != null && previous.originalUrl == original && previous.displayUrl == display -> previous
            page.originalUrl == original && page.displayUrl == display -> page
            else -> page.copy(originalUrl = original, displayUrl = display)
        }
    }
}

// page 是作品内的可见下标。localSlot 是下载文件槽，缺页时不能用可见下标或网络 URL 代替。
data class ViewerPage(
    val work: Work,
    val page: Int,
    val size: Int,
    val info: IllustPageInfo,
    val localSlot: Int? = null,
) {
    val animated get() = localSlot == null && work.kind == Kind.UGOIRA
    fun image(original: Boolean) = if (localSlot == null) info.image(original) else null
}

fun Work.viewerPages(
    local: LocalImagePages? = null,
    loaded: List<IllustPageInfo>? = null,
): List<ViewerPage> {
    if (local != null) {
        val placeholder = IllustPageInfo(null, null)
        return List(local.numbers.size) { index ->
            ViewerPage(this, index, local.numbers.size, placeholder, requireNotNull(local.slot(index)))
        }
    }
    val raw = loaded ?: if (isImage) detailPages() else {
        List(maxOf(pages.size, originals.size, 1)) { index ->
            IllustPageInfo(pages.getOrNull(index) ?: cover?.takeIf { index == 0 }, originals.getOrNull(index))
        }
    }
    val pages = loaded ?: raw.resolveViewerPages(emptyList())
    if (pages.isEmpty()) return listOf(ViewerPage(this, 0, 1, IllustPageInfo(cover, null, width, height)))
    return pages.mapIndexed { index, info -> ViewerPage(this, index, pages.size, info) }
}

@Stable
class ViewerSession internal constructor(val position: ViewerPosition) {
    var bars by mutableStateOf(true)
        private set
    var menu by mutableStateOf(false)
        private set
    var scrubber by mutableStateOf(false)
    var playing by mutableStateOf(true)
    var exporting by mutableStateOf(false)
    var wallpaper by mutableStateOf<String?>(null)
    private val zoomedPages = mutableStateMapOf<Int, Boolean>()
    private val zoomIndex get() = if (position.seamless) 0 else position.currentPage
    val zoomed get() = zoomedPages[zoomIndex] == true
    val unobstructed get() = !menu && !exporting && wallpaper == null

    fun setZoomed(index: Int, zoomed: Boolean) {
        if (zoomed) zoomedPages[index] = true else zoomedPages.remove(index)
    }

    fun toggleBars() {
        scrubber = false
        bars = !bars
    }

    fun showMenu() {
        scrubber = false
        bars = true
        menu = true
    }

    fun dismissMenu() {
        menu = false
    }

    fun back(onBack: () -> Unit) {
        when {
            menu -> dismissMenu()
            scrubber -> scrubber = false
            else -> onBack()
        }
    }

    fun tap(x: Float, width: Int, enabled: Boolean) {
        position.tap(x, width, enabled && !zoomed, bars, ::toggleBars)
    }
}

@Composable
fun rememberViewerSession(
    contentKey: Any,
    start: Int,
    count: Int,
    orientation: ViewerOrientation,
): ViewerSession {
    val position = rememberViewerPosition(contentKey, start, count, orientation)
    return remember(position) { ViewerSession(position) }
}

@Composable
fun ViewerSession.DisplayPages(
    pages: List<*>,
    onBack: () -> Unit,
    skipInitial: Boolean,
    save: suspend (Int) -> Unit,
    strip: @Composable (LazyListState) -> Unit = {},
    page: @Composable (index: Int, current: Boolean) -> Unit,
) {
    BackHandler(menu || scrubber) { back(onBack) }
    val report by rememberUpdatedState(save)
    LaunchedEffect(this, pages) {
        snapshotFlow { position.settledPage }.filterNotNull().drop(if (skipInitial) 1 else 0)
            .collectLatest { if (it in pages.indices) report(it) }
    }
    ViewerPages(position, zoomed, strip, page)
}
