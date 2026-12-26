package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.common.config.Tour
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import com.pixiv.reader.core.common.config.detailImage
import com.pixiv.reader.core.common.media.FramePlayback
import com.pixiv.reader.core.ui.component.detail.ReverseSearchMenuItems
import com.pixiv.reader.core.ui.component.detail.browseWindow
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.image.UgoiraFrameContent
import com.pixiv.reader.core.ui.component.image.UgoiraLoading
import com.pixiv.reader.core.ui.component.image.ZoomableVerticalCanvas
import com.pixiv.reader.core.ui.component.image.resolveFallbackAspectRatio
import com.pixiv.reader.core.ui.component.image.ImagePageId
import com.pixiv.reader.core.ui.component.image.PageMeasurements
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.viewer.GifExportSheet
import com.pixiv.reader.feature.viewer.ViewerChrome
import com.pixiv.reader.feature.viewer.ViewerFrame
import com.pixiv.reader.feature.viewer.ViewerGestureHints
import com.pixiv.reader.feature.viewer.ViewerPages
import com.pixiv.reader.feature.viewer.ViewerSelection
import com.pixiv.reader.feature.viewer.WallpaperConfirmDialog
import com.pixiv.reader.feature.viewer.rememberViewerPosition
import com.pixiv.reader.feature.viewer.rememberViewerPull
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal data class ViewerPage(val work: Work, val page: Int, val size: Int) {
    fun image(original: Boolean) = detailImage(work.pages.getOrNull(page), work.originals.getOrNull(page), original)
        ?: work.cover?.takeIf { page == 0 && it.isNotBlank() }
}

private fun viewerPages(selected: Work, listing: BrowseState?, prefs: Preferences): List<ViewerPage> {
    val loaded = listing?.takeIf { it.selection?.key == selected.key }
        ?.let { it.results(it.query).controller?.state?.value?.items }
        .orEmpty()
    val works = loaded.browseWindow(selected.key, loaded.size) { work ->
        work.key.takeIf { work.isImage && work.id > 0 && work.allowedBy(prefs) }
    }.ifEmpty { listOf(selected) }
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
    val local = remember(offline) { offline?.imagePages() }
    fun downloaded(index: Int) = if (offline == null) null
        else DownloadPage(offline.key, local?.slot(index) ?: -1, offline.owner)
    if (offline == null && !route.work.allowedBy(prefs)) {
        Feedback(Res.string.content_filtered_empty)
        return
    }
    val pages = remember(route, listing, prefs.hideAdult, prefs.hideAi, prefs.mutedTags, prefs.blockedUsers, prefs.blockedWorks) {
        if (offline == null) viewerPages(route.work, listing, prefs)
        else {
            val count = requireNotNull(local).numbers.size
            List(count) { ViewerPage(route.work, it, count) }
        }
    }
    if (pages.isEmpty()) {
        Feedback(if (offline != null) Res.string.offline_image_missing else Res.string.content_filtered_empty)
        return
    }
    val start = remember(pages, route.page) {
        val first = pages.indexOfFirst { it.work.key == route.work.key }
        first + route.page.coerceIn(0, pages[first].size - 1)
    }
    val orientation = ViewerOrientation.from(prefs.viewerOrientation)
    val position = rememberViewerPosition(route.work.key to offline?.key, start, pages.size, orientation)
    val seamless = position.seamless
    val measurements = remember(route) { PageMeasurements() }
    val index = position.currentPage
    val visible = pages[index]
    val work = app.shown(visible.work)
    var manualOriginal by remember(route) { mutableStateOf<Boolean?>(null) }
    val originals = LocalIllustDisplayConfig.current.shouldUseOriginalDetail(manualOriginal)
    val animated = offline == null && work.kind == Kind.UGOIRA
    var playing by remember(work.key) { mutableStateOf(true) }
    var download by remember(work.key) { mutableStateOf(false) }
    var edit by remember(work.key) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var bars by remember { mutableStateOf(true) }
    var scrubber by remember(work.key) { mutableStateOf(false) }
    val settled = position.settledPage
    LaunchedEffect(offline, pages, settled) {
        if (settled == null) return@LaunchedEffect
        val selected = pages.getOrNull(settled)?.work ?: return@LaunchedEffect
        if (offline != null) {
            val slot = local?.slot(settled) ?: return@LaunchedEffect
            app.library.savePosition(offline.key.id, offline.key.imageSource, slot, offline.work.title)
            delay(350)
            app.library.flushPositions()
        } else if (listing?.selection != null && pages.first().work.key != pages.last().work.key &&
            listing.selection?.key != selected.key) {
            listing.pane.replace(selected)
            app.runTask { app.library.remember(selected) }
        }
    }
    if (offline != null) DisposableEffect(offline.key) {
        onDispose { app.runTask { app.library.flushPositions() } }
    }
    var zoom by remember(index, orientation) { mutableFloatStateOf(1f) }
    var pan by remember(index, orientation) { mutableStateOf(Offset.Zero) }
    fun scale(next: Float) {
        zoom = next.coerceIn(1f, 8f)
        if (zoom == 1f) pan = Offset.Zero
    }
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
    if (download) {
        fun enqueue(format: String) = app.runTask {
            app.downloads.enqueue(work, format)
            app.message(Res.string.desktop_queue_added)
        }
        GifExportSheet(
            onDismiss = { download = false },
            onExport = { enqueue(it.format.lowercase()) },
            onOriginal = { enqueue("original") },
        )
    }
    if (edit) BookmarkDialog(work) { edit = false }
    val artwork = LocalArtwork.current
    var wallpaper by remember { mutableStateOf<String?>(null) }
    wallpaper?.let { url ->
        WallpaperConfirmDialog(
            onConfirm = {
                wallpaper = null
                val current = app.connectionCheck()
                app.runTask(Res.string.viewer_msg_wallpaper_failed_generic) {
                    if (current() && artwork.setWallpaper(url) { current() } && current()) {
                        app.message(Res.string.viewer_msg_wallpaper_set)
                    }
                }
            },
            onDismiss = { wallpaper = null },
        )
    }
    val unobstructed = !menu && !edit && !download && wallpaper == null
    val pull = rememberViewerPull(
        zoom == 1f && unobstructed && !seamless &&
            (animated || orientation == ViewerOrientation.HORIZONTAL || pages.size <= 1),
        app.back,
    )
    val shortcuts = Modifier.focusRequester(focus).onPreviewKeyEvent {
        if (it.type != KeyEventType.KeyDown || menu || download || edit || wallpaper != null) return@onPreviewKeyEvent false
        when (it.key) {
            Key.DirectionLeft, Key.DirectionUp, Key.PageUp -> position.step(-1)
            Key.DirectionRight, Key.DirectionDown, Key.PageDown -> position.step(1)
            Key.Plus, Key.Equals -> if (!seamless) scale(zoom * 1.25f)
            Key.Minus -> if (!seamless) scale(zoom / 1.25f)
            Key.Zero -> if (!seamless) scale(1f)
            Key.Spacebar -> if (animated) playing = !playing else position.step(1)
            else -> return@onPreviewKeyEvent false
        }
        true
    }.focusable()
    ViewerFrame(pull, shortcuts, content = {
        ViewerPages(
            position = position,
            zoomed = zoom > 1f,
            strip = { strip ->
                ZoomableVerticalCanvas(
                    contentKey = route.work.key,
                    state = strip,
                    onToggleChrome = ::toggleBars,
                    onLongClick = ::showMenu,
                    modifier = Modifier.fillMaxSize().contextMenu(true, ::showMenu),
                ) {
                    items(pages.size, key = { it }) { page ->
                        val item = pages[page]
                        val source = offline?.key?.imageSource ?: item.image(originals)
                        val id = ImagePageId(item.work.id, local?.slot(page) ?: item.page, source)
                        val fallback = resolveFallbackAspectRatio(item.work.width, item.work.height)
                        val ratio = measurements.stripRatio(id, 0, 0, fallback)
                        val canvas = Modifier.fillMaxWidth().aspectRatio(ratio)
                        if (offline == null && item.work.kind == Kind.UGOIRA && index == page) {
                            AnimatedWork(item.work, playing, canvas)
                        } else {
                            PixivImage(
                                item.image(originals), canvas, item.work.title, ContentScale.Fit, showProgress = true,
                                downloaded = downloaded(page), transparent = true,
                                pageNumber = local?.number(page) ?: (item.page + 1),
                                onLoaded = { w, h -> measurements.record(id, w, h) },
                            )
                        }
                    }
                }
            },
        ) { page, isCurrent ->
            val item = pages[page]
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
                }.pointerInput(page, position, prefs.viewerTapPaging, visible.size, isCurrent) {
                    detectTapGestures(
                        onDoubleTap = { scale(if (zoom > 1f) 1f else 2f) },
                        onLongPress = { showMenu() },
                        onTap = { point ->
                            position.tap(
                                point.x, size.width, prefs.viewerTapPaging && zoom == 1f && visible.size > 1,
                                bars, ::toggleBars,
                            )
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
                        downloaded = downloaded(page), transparent = true,
                    )
                }
            }
        }
    }) {
        val first = index - visible.page
        val selected = remember(work.id, visible.size, animated, offline != null, first) {
            ViewerSelection(work.id, visible.size, animated, offline != null, first)
        }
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
            onOriginal = { manualOriginal = !originals },
            onJumpToPage = { page -> selected.page(page)?.let { position.jump(it) } },
            onOrientation = { mode -> app.runTask { app.changePreferences { it.copy(viewerOrientation = mode.value) } } },
            onTapPaging = { tap -> app.runTask { app.changePreferences { it.copy(viewerTapPaging = tap) } } },
            onVolumeKeyPaging = null,
            offlinePages = local,
            remoteActions = selected.remoteActions && work.isImage,
            canWallpaper = selected.wallpaper(artwork.canSetWallpaper && visible.image(true) != null),
            onOpenOnline = if (offline != null && work.isImage && work.id > 0) ({
                app.navigate(Destination.Detail(work))
            }) else null,
            preview = { page ->
                selected.page(page)?.let { absolute ->
                    PixivImage(pages.getOrNull(absolute)?.image(false), Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                        downloaded = downloaded(absolute))
                }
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
                        Action(Icons.Filled.ChevronLeft, Res.string.desktop_newer, index > 0) { menu = false; position.step(-1) }
                        Text("${local?.number(visible.page) ?: (visible.page + 1)} / ${local?.total ?: visible.size}")
                        Action(Icons.Filled.ChevronRight, Res.string.desktop_older, index < pages.lastIndex) { menu = false; position.step(1) }
                    }
                }
            },
        )
        ViewerGestureHints(
            visible = Tour.VIEWER.visible(prefs.seenTours) && unobstructed && !pull.dragging,
            isGif = animated,
            pageCount = visible.size,
            orientation = orientation,
            scrubberExpanded = scrubber,
            onDismiss = { app.completeTour(Tour.VIEWER) },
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
internal fun AnimatedWork(work: Work, playing: Boolean, modifier: Modifier, inViewer: Boolean = true) {
    val app = LocalApp.current
    val loader = LocalArtwork.current
    var attempt by remember(work.id) { mutableIntStateOf(0) }
    var frames by remember(work.id, loader, attempt) { mutableStateOf<Frames?>(null) }
    var current by remember(work.id, loader, attempt) { mutableStateOf<ImageBitmap?>(null) }
    var error by remember(work.id, loader, attempt) { mutableStateOf(false) }
    LaunchedEffect(work.id, loader, attempt) {
        try {
            frames = loader.animation(app.catalog.animation(work.id))
        } catch (e: CancellationException) {
            if (isActive) error = true
            throw e
        } catch (_: Exception) {
            error = true
        }
    }
    val sequence = frames
    if (sequence != null) {
        val playback = remember(sequence) { FramePlayback(sequence.count, sequence::duration) }
        DisposableEffect(sequence) {
            onDispose { sequence.close() }
        }
        LaunchedEffect(sequence, playing) {
            try {
                playback.play(playing, sequence::frame) { current = it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
            }
        }
    }
    if (error) {
        Feedback(Res.string.viewer_msg_ugoira_load_failed, retry = { attempt++ })
    } else {
        UgoiraFrameContent(current, modifier, ContentScale.Fit, contentDescription = work.title) {
            if (inViewer) UgoiraLoading() else Feedback(Res.string.viewer_hint_ugoira, loading = true)
        }
    }
}
