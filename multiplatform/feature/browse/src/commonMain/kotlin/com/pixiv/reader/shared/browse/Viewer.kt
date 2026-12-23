package com.pixiv.reader.shared.browse

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.*
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.image.ZoomableVerticalCanvas
import com.pixiv.reader.core.ui.component.image.resolveFallbackAspectRatio
import com.pixiv.reader.core.ui.component.image.resolvePageAspectRatio
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.viewer.ViewerChrome
import com.pixiv.reader.feature.viewer.ViewerGestureHints
import com.pixiv.reader.feature.viewer.rememberViewerPull
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.core.ui.component.detail.ReverseSearchMenuItems
import com.pixiv.reader.shared.resources.*
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal data class ViewerPage(val work: Work, val page: Int, val size: Int) {
    fun image(original: Boolean) = work.originals.getOrNull(page)?.takeIf { original }
        ?: work.pages.getOrNull(page) ?: work.originals.getOrNull(page) ?: work.cover
}

private fun viewerPages(selected: Work, listing: BrowseState?, prefs: Preferences): List<ViewerPage> {
    val loaded = listing?.takeIf { it.selection?.key == selected.key }
        ?.let { it.results(it.query).controller?.state?.value?.items }
        .orEmpty().filter { it.isImage && it.allowedBy(prefs) }
    val works = if (loaded.any { it.key == selected.key }) loaded else listOf(selected)
    return buildList {
        for (item in works) {
            val work = if (item.key == selected.key) selected else item
            val count = if (work.kind == Kind.UGOIRA) 1 else maxOf(work.pages.size, work.originals.size, 1)
            repeat(count) { add(ViewerPage(work, it, count)) }
        }
    }
}

@Composable
fun Viewer(route: Destination.Viewer, listing: BrowseState?) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val offline = route.downloaded
    if (offline == null && !route.work.allowedBy(prefs)) {
        Feedback(Res.string.content_filtered_empty)
        return
    }
    val pages = remember(route, listing, prefs.hideAdult, prefs.hideAi, prefs.mutedTags, prefs.blockedUsers, prefs.blockedWorks) {
        if (offline == null) viewerPages(route.work, listing, prefs)
        else List(offline.files.size) { ViewerPage(route.work, it, offline.files.size) }
    }
    if (pages.isEmpty()) {
        Feedback(Res.string.content_filtered_empty)
        return
    }
    val start = remember(pages) {
        val first = pages.indexOfFirst { it.work.key == route.work.key }
        first + route.page.coerceIn(0, pages[first].size - 1)
    }
    val orientation = ViewerOrientation.from(prefs.viewerOrientation)
    var position by rememberSaveable(route.work.key, start) { mutableIntStateOf(start) }
    val pager = rememberPagerState(initialPage = position) { pages.size }
    val strip = rememberLazyListState(initialFirstVisibleItemIndex = position)
    val seamless = orientation == ViewerOrientation.SEAMLESS && pages.size > 1
    var positionApplied by remember(seamless) { mutableStateOf(false) }
    LaunchedEffect(seamless) {
        val target = position.coerceIn(pages.indices)
        if (seamless) strip.scrollToItem(target) else pager.scrollToPage(target)
        positionApplied = true
    }
    val index = when {
        !positionApplied -> position
        seamless -> strip.firstVisibleItemIndex
        else -> pager.currentPage
    }.coerceIn(pages.indices)
    val visible = pages[index]
    val work = app.shown(visible.work)
    val preferOriginal = LocalIllustDisplayConfig.current.shouldUseOriginalDetail()
    var originals by remember(preferOriginal) { mutableStateOf(preferOriginal) }
    val animated = offline == null && work.kind == Kind.UGOIRA
    var playing by remember(work.key) { mutableStateOf(true) }
    var download by remember(work.key) { mutableStateOf(false) }
    var edit by remember(work.key) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var bars by remember { mutableStateOf(true) }
    var scrubber by remember(work.key) { mutableStateOf(false) }
    val settled = if (seamless) index else pager.settledPage
    LaunchedEffect(positionApplied, settled) {
        if (!positionApplied) return@LaunchedEffect
        position = settled
        val selected = pages.getOrNull(settled)?.work ?: return@LaunchedEffect
        if (offline != null) {
            app.library.savePosition(offline.key.id, offline.key.imageSource, settled, offline.work.title)
            delay(350)
            app.library.flushPositions()
        } else if (listing?.selection != null && pages.first().work.key != pages.last().work.key &&
            listing.selection?.key != selected.key) {
            listing.selection = selected
            app.runTask { app.library.remember(selected) }
        }
    }
    if (offline != null) DisposableEffect(offline.key) {
        onDispose { app.runTask { app.library.flushPositions() } }
    }
    val scope = rememberCoroutineScope()
    var zoom by remember(index, orientation) { mutableFloatStateOf(1f) }
    var pan by remember(index, orientation) { mutableStateOf(Offset.Zero) }
    fun scale(next: Float) {
        zoom = next.coerceIn(1f, 8f)
        if (zoom == 1f) pan = Offset.Zero
    }
    fun jump(target: Int, animate: Boolean) {
        scope.launch {
            val next = target.coerceIn(pages.indices)
            when {
                seamless && animate -> strip.animateScrollToItem(next)
                seamless -> strip.scrollToItem(next)
                animate -> pager.animateScrollToPage(next)
                else -> pager.scrollToPage(next)
            }
        }
    }
    fun step(direction: Int) = jump(index + direction, true)
    fun showMenu() {
        scrubber = false
        bars = true
        menu = true
    }
    fun toggleBars() {
        scrubber = false
        bars = !bars
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler(menu || scrubber) { menu = false; scrubber = false }
    if (download) DownloadDialog(work) { download = false }
    if (edit) BookmarkDialog(work) { edit = false }
    val artwork = LocalArtwork.current
    var wallpaper by remember { mutableStateOf<String?>(null) }
    wallpaper?.let { url ->
        ConfirmDialog(
            title = stringResource(Res.string.viewer_wallpaper_confirm_title),
            message = stringResource(Res.string.viewer_wallpaper_confirm_message),
            confirmText = stringResource(Res.string.viewer_cd_set_wallpaper),
            onConfirm = {
                wallpaper = null
                app.runTask(Res.string.viewer_msg_wallpaper_failed_generic) {
                    artwork.setWallpaper(url)
                    app.message(Res.string.viewer_msg_wallpaper_set)
                }
            },
            onDismiss = { wallpaper = null },
            variant = ConfirmDialogVariant.NEUTRAL,
        )
    }
    val unobstructed = !menu && !edit && !download && wallpaper == null
    val pull = rememberViewerPull(
        zoom == 1f && unobstructed && !seamless &&
            (animated || orientation == ViewerOrientation.HORIZONTAL || pages.size <= 1),
        app.back,
    )
    Box(Modifier.fillMaxSize().focusRequester(focus).onPreviewKeyEvent {
        if (it.type != KeyEventType.KeyDown || menu || download || edit || wallpaper != null) return@onPreviewKeyEvent false
        when (it.key) {
            Key.DirectionLeft, Key.DirectionUp, Key.PageUp -> step(-1)
            Key.DirectionRight, Key.DirectionDown, Key.PageDown -> step(1)
            Key.Plus, Key.Equals -> if (!seamless) scale(zoom * 1.25f)
            Key.Minus -> if (!seamless) scale(zoom / 1.25f)
            Key.Zero -> if (!seamless) scale(1f)
            Key.Spacebar -> if (animated) playing = !playing else step(1)
            else -> return@onPreviewKeyEvent false
        }
        true
    }.focusable().background(ViewerScrim.copy(alpha = pull.scrimAlpha))) {
        Box(Modifier.fillMaxSize().then(pull.modifier)) {
            if (seamless) {
                val ratios = remember(pages) { mutableStateMapOf<Int, Float>() }
                ZoomableVerticalCanvas(
                    contentKey = route.work.key,
                    state = strip,
                    onToggleChrome = ::toggleBars,
                    onLongClick = ::showMenu,
                    modifier = Modifier.fillMaxSize().contextMenu(true, ::showMenu),
                ) {
                    items(pages.size, key = { it }) { page ->
                        val item = pages[page]
                        val ratio = ratios[page] ?: resolveFallbackAspectRatio(item.work.width, item.work.height)
                        val canvas = Modifier.fillMaxWidth().aspectRatio(ratio)
                        if (offline == null && item.work.kind == Kind.UGOIRA && index == page) {
                            AnimatedWork(item.work, playing, canvas)
                        } else {
                            PixivImage(
                                item.image(originals), canvas, item.work.title, ContentScale.Fit, showProgress = true,
                                downloaded = offline?.let { DownloadPage(it.key, page) }, transparent = true,
                                onLoaded = { w, h -> ratios[page] = resolvePageAspectRatio(w, h, ratio) },
                            )
                        }
                    }
                }
            } else {
                val render: @Composable (Int) -> Unit = { page ->
                    val item = pages[page]
                    val isCurrent = page == pager.currentPage
                    Box(Modifier.fillMaxSize().clipToBounds().contextMenu(isCurrent, ::showMenu)
                        .pointerInput(page) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.type != PointerEventType.Scroll) continue
                                    val change = event.changes.firstOrNull() ?: continue
                                    if (change.scrollDelta.y != 0f) {
                                        scale(if (change.scrollDelta.y < 0f) zoom * 1.15f else zoom / 1.15f)
                                        change.consume()
                                    }
                                }
                            }
                        }.pointerInput(page, prefs.viewerTapPaging, pages.size, isCurrent) {
                            detectTapGestures(
                                onDoubleTap = { scale(if (zoom > 1f) 1f else 2f) },
                                onLongPress = { showMenu() },
                                onTap = { point ->
                                    val edge = prefs.viewerTapPaging && zoom == 1f && visible.size > 1
                                    when {
                                        edge && point.x < size.width * 0.28f -> if (bars) toggleBars() else step(-1)
                                        edge && point.x > size.width * 0.72f -> if (bars) toggleBars() else step(1)
                                        else -> toggleBars()
                                    }
                                },
                            )
                        }.pointerInput(page, zoom > 1f) {
                            if (zoom > 1f) detectTransformGestures { _, offset, factor, _ ->
                                scale(zoom * factor)
                                val x = size.width * (zoom - 1f) / 2
                                val y = size.height * (zoom - 1f) / 2
                                pan = Offset((pan.x + offset.x).coerceIn(-x, x), (pan.y + offset.y).coerceIn(-y, y))
                            }
                        }) {
                        val canvas = Modifier.fillMaxSize().graphicsLayer {
                            if (isCurrent) {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = pan.x
                                translationY = pan.y
                            }
                        }
                        if (offline == null && item.work.kind == Kind.UGOIRA && isCurrent) {
                            AnimatedWork(item.work, playing, canvas)
                        } else {
                            PixivImage(
                                item.image(originals), canvas, item.work.title, ContentScale.Fit, showProgress = true,
                                downloaded = offline?.let { DownloadPage(it.key, page) }, transparent = true,
                            )
                        }
                    }
                }
                if (orientation == ViewerOrientation.VERTICAL) {
                    VerticalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = zoom == 1f,
                        beyondViewportPageCount = 1) { render(it) }
                } else {
                    HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = zoom == 1f,
                        beyondViewportPageCount = 1) { render(it) }
                }
            }
        }
        val first = index - visible.page
        ViewerChrome(
            illustId = work.id,
            title = work.title,
            currentIndex = visible.page,
            pageCount = visible.size,
            showBars = bars && !pull.dragging,
            menuExpanded = menu,
            scrubberExpanded = scrubber,
            isBookmarked = work.bookmarked,
            isOriginal = originals,
            isGif = animated,
            orientation = orientation,
            tapPaging = prefs.viewerTapPaging,
            volumeKeyPaging = false,
            onBack = app.back,
            onOpenMenu = ::showMenu,
            onDismissMenu = { menu = false },
            onToggleScrubber = { scrubber = !scrubber },
            onBookmark = { app.bookmark(work, !work.bookmarked, prefs.privateFavorites) },
            onEditBookmark = { edit = true },
            onDownloadCurrent = {
                menu = false
                if (animated) download = true else app.runTask {
                    app.downloads.enqueue(work, "original", visible.page.toString())
                    app.message(Res.string.desktop_queue_added)
                }
            },
            onWallpaper = { wallpaper = visible.image(true) },
            onOriginal = { originals = !originals },
            onJumpToPage = { jump(first + it, false) },
            onOrientation = { mode -> app.runTask { app.changePreferences { it.copy(viewerOrientation = mode.value) } } },
            onTapPaging = { tap -> app.runTask { app.changePreferences { it.copy(viewerTapPaging = tap) } } },
            onVolumeKeyPaging = null,
            remoteActions = offline == null && work.isImage && work.id > 0,
            canWallpaper = offline == null && artwork.canSetWallpaper && visible.image(true) != null,
            preview = { page ->
                PixivImage(pages[first + page].image(false), Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                    downloaded = offline?.let { DownloadPage(it.key, first + page) })
            },
            menuExtras = {
                if (offline == null) ReverseSearchMenuItems(visible.image(false), { menu = false })
                if (animated) DropdownMenuItem(
                    text = { Text(stringResource(if (playing) Res.string.desktop_pause else Res.string.desktop_play)) },
                    onClick = { menu = false; playing = !playing },
                )
                if (!seamless) {
                    DropdownMenuItem(text = { Text(stringResource(Res.string.desktop_zoom_in)) }, enabled = zoom < 8f,
                        leadingIcon = { Icon(Icons.Filled.ZoomIn, null) }, onClick = { menu = false; scale(zoom * 1.25f) })
                    DropdownMenuItem(text = { Text(stringResource(Res.string.desktop_zoom_out)) }, enabled = zoom > 1f,
                        leadingIcon = { Icon(Icons.Filled.ZoomOut, null) }, onClick = { menu = false; scale(zoom / 1.25f) })
                }
                if (pages.size > 1) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically) {
                        Action(Icons.Filled.ChevronLeft, Res.string.desktop_newer, index > 0) { menu = false; step(-1) }
                        Text("${visible.page + 1} / ${visible.size}")
                        Action(Icons.Filled.ChevronRight, Res.string.desktop_older, index < pages.lastIndex) { menu = false; step(1) }
                    }
                }
            },
        )
        ViewerGestureHints(
            visible = "viewer" !in prefs.seenTours && unobstructed && !pull.dragging,
            isGif = animated,
            pageCount = visible.size,
            orientation = orientation,
            scrubberExpanded = scrubber,
            onDismiss = { app.completeTour("viewer") },
        )
        if (zoom != 1f && bars) {
            Surface(modifier = Modifier.align(Alignment.TopEnd).padding(top = 64.dp, end = Spacing.lg),
                color = ImageScrim, contentColor = Color.White, shape = AppShapes.pill) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${(zoom * 100).toInt()}%", modifier = Modifier.padding(start = Spacing.md))
                    Action(Icons.Filled.FitScreen, Res.string.desktop_zoom_reset) { scale(1f) }
                }
            }
        }
    }
}

@Composable
internal fun AnimatedWork(work: Work, playing: Boolean, modifier: Modifier) {
    val app = LocalApp.current
    val loader = LocalArtwork.current
    var frames by remember { mutableStateOf<Frames?>(null) }
    var current by remember { mutableStateOf<ImageBitmap?>(null) }
    var index by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(work.id, loader, attempt) {
        error = false
        try {
            frames = loader.animation(app.catalog.animation(work.id))
        } catch (e: CancellationException) { throw e } catch (_: Exception) { error = true }
    }
    LaunchedEffect(frames, playing) {
        val sequence = frames ?: return@LaunchedEffect
        try {
            while (playing || current == null) {
                val start = TimeSource.Monotonic.markNow()
                current = sequence.frame(index)
                delay((sequence.duration(index) - start.elapsedNow().inWholeMilliseconds).coerceAtLeast(1))
                index = (index + 1) % sequence.count
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { error = true }
    }
    val image = current
    when {
        error -> Feedback(Res.string.viewer_msg_ugoira_load_failed, retry = { attempt++ })
        image == null -> Feedback(Res.string.viewer_hint_ugoira, loading = true)
        else -> Image(image, work.title, modifier, contentScale = ContentScale.Fit)
    }
}
