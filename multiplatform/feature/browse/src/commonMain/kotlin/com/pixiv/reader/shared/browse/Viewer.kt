package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.QuickBookmarks
import com.pixiv.reader.core.common.config.Tour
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.ui.component.image.AnimationPlayer
import com.pixiv.reader.core.ui.component.detail.ReverseSearchMenuItems
import com.pixiv.reader.core.ui.component.detail.browseWindow
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.image.UgoiraLoading
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.viewer.ViewerPage
import com.pixiv.reader.feature.viewer.ViewerSession
import com.pixiv.reader.feature.viewer.ViewerSurface
import com.pixiv.reader.feature.viewer.viewerPages
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.delay

private fun viewerPages(selected: Work, listing: BrowseState?, prefs: Preferences): List<ViewerPage> {
    val loaded = listing?.takeIf { it.selection?.key == selected.key }
        ?.let { it.results(it.query).controller?.state?.value?.items }
        .orEmpty()
    val works = loaded.browseWindow(selected.key, loaded.size) { work ->
        work.key.takeIf { work.isImage && work.id > 0 && work.allowedBy(prefs) }
    }.ifEmpty { listOf(selected) }
    return works.flatMap { (if (it.key == selected.key) selected else it).viewerPages() }
}

@Composable
fun Viewer(route: Destination.Viewer, listing: BrowseState?) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val offline = route.downloaded
    val local = offline?.pages
    val key = remember(route) { offline?.let { DownloadKey("illust", route.work.id, "original", it.scope) } }
    fun downloaded(page: ViewerPage) = offline?.let {
        DownloadPage(requireNotNull(key), requireNotNull(page.localSlot), it.owner)
    }
    if (offline == null && !route.work.allowedBy(prefs)) {
        Feedback(Res.string.content_filtered_empty)
        return
    }
    val pages = remember(route, listing, prefs.hideAdult, prefs.hideAi, prefs.mutedTags, prefs.blockedUsers, prefs.blockedWorks) {
        if (local == null) viewerPages(route.work, listing, prefs) else route.work.viewerPages(local)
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
    val artwork = LocalArtwork.current
    val scope = rememberCoroutineScope()
    val bookmarks = remember(app, route) {
        QuickBookmarks(scope, app.relations, { app.library.preferences.value.privateFavorites }, app.catalog::bookmarkTags) {
            app.failure(it)
        }
    }
    val editing = bookmarks.isOpen
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    if (offline != null) DisposableEffect(key) {
        onDispose { app.runTask { app.library.flushPositions() } }
    }
    fun enqueue(work: Work, format: String, page: String = "") {
        app.runTask {
            app.downloads.enqueue(work, format, page)
            app.message(Res.string.desktop_queue_added)
        }
    }
    val zoom = remember(route, orientation) { DesktopZoom() }
    ViewerSurface(
        contentKey = route.work.key to key,
        pages = pages,
        start = start,
        orientation = orientation,
        display = LocalIllustDisplayConfig.current,
        tapPaging = prefs.viewerTapPaging,
        local = local,
        bookmarks = bookmarks, bookmarkFailed = { app.failure(it) },
        showHints = Tour.VIEWER.visible(prefs.seenTours),
        onDismissHint = { app.completeTour(Tour.VIEWER) },
        onBack = app.back,
        shown = app::shown,
        onDownload = { work, page -> enqueue(work, "original", page.toString()) },
        onExport = { work, format -> enqueue(work, format.format.lowercase()) },
        onExportOriginal = { enqueue(it, "original") },
        onWallpaper = if (!artwork.canSetWallpaper) null else { url ->
            val current = app.connectionCheck()
            app.runTask(Res.string.viewer_msg_wallpaper_failed_generic) {
                if (current() && artwork.setWallpaper(url) { current() } && current()) {
                    app.message(Res.string.viewer_msg_wallpaper_set)
                }
            }
        },
        onOrientation = { mode -> app.runTask { app.changePreferences { it.copy(viewerOrientation = mode.value) } } },
        onTapPaging = { tap -> app.runTask { app.changePreferences { it.copy(viewerTapPaging = tap) } } },
        onOpenOnline = { app.navigate(Destination.Detail(it)) },
        onSettled = { item ->
            if (offline != null) {
                app.library.savePosition(route.work.id, requireNotNull(key).imageSource, requireNotNull(item.localSlot), route.work.title)
                delay(350)
                app.library.flushPositions()
            } else if (listing?.selection != null && pages.first().work.key != pages.last().work.key &&
                listing.selection?.key != item.work.key) {
                listing.pane.replace(item.work)
                app.runTask { app.library.remember(item.work) }
            }
        },
        input = { window, visible ->
            val position = window.position
            LaunchedEffect(window, position.currentPage) { zoom.scale(window, 1f) }
            Modifier.focusRequester(focus).onPreviewKeyEvent {
                if (it.type != KeyEventType.KeyDown || !window.unobstructed || editing) return@onPreviewKeyEvent false
                when (it.key) {
                    Key.DirectionUp -> position.step(-1)
                    Key.DirectionDown -> position.step(1)
                    Key.Plus, Key.Equals -> if (!position.seamless) zoom.scale(window, zoom.value * 1.25f)
                    Key.Minus -> if (!position.seamless) zoom.scale(window, zoom.value / 1.25f)
                    Key.Zero -> if (!position.seamless) zoom.scale(window, 1f)
                    Key.Spacebar -> if (visible.animated) window.playing = !window.playing else return@onPreviewKeyEvent false
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
        },
        stripInput = { Modifier.contextMenu(true, it::showMenu) },
        strip = { item, original, current, ratio, number, record, window ->
            val canvas = Modifier.fillMaxWidth().aspectRatio(ratio)
            if (item.animated && current) AnimatedWork(item.work, window.playing, canvas)
            else PixivImage(
                item.image(original), canvas, item.work.title, ContentScale.Fit, showProgress = true,
                downloaded = downloaded(item), transparent = true, pageNumber = number, onLoaded = record,
            )
        },
        page = { item, window, original, current ->
            zoom.Page(window, item, current, prefs.viewerTapPaging) { canvas ->
                if (item.animated && current) AnimatedWork(item.work, window.playing, canvas)
                else PixivImage(
                    item.image(original), canvas, item.work.title, ContentScale.Fit, showProgress = true,
                    downloaded = downloaded(item), transparent = true,
                )
            }
        },
        preview = { item ->
            PixivImage(item.image(false), Modifier.fillMaxSize(), contentScale = ContentScale.Crop, downloaded = downloaded(item))
        },
        menuExtras = { window, visible ->
            val index = window.position.currentPage
            if (offline == null) ReverseSearchMenuItems(visible.image(false), window::dismissMenu)
            if (visible.animated) DropdownMenuItem(
                text = { Text(stringResource(if (window.playing) Res.string.desktop_pause else Res.string.desktop_play)) },
                onClick = { window.dismissMenu(); window.playing = !window.playing },
            )
            if (!window.position.seamless) {
                DropdownMenuItem(text = { Text(stringResource(Res.string.desktop_zoom_in)) }, enabled = zoom.value < 8f,
                    leadingIcon = { Icon(Icons.Filled.ZoomIn, null) }, onClick = { window.dismissMenu(); zoom.scale(window, zoom.value * 1.25f) })
                DropdownMenuItem(text = { Text(stringResource(Res.string.desktop_zoom_out)) }, enabled = zoom.value > 1f,
                    leadingIcon = { Icon(Icons.Filled.ZoomOut, null) }, onClick = { window.dismissMenu(); zoom.scale(window, zoom.value / 1.25f) })
            }
            if (pages.size > 1) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    Action(Icons.Filled.ChevronLeft, Res.string.desktop_newer, index > 0) { window.dismissMenu(); window.position.step(-1) }
                    Text("${local?.number(visible.page) ?: (visible.page + 1)} / ${local?.total ?: visible.size}")
                    Action(Icons.Filled.ChevronRight, Res.string.desktop_older, index < pages.lastIndex) { window.dismissMenu(); window.position.step(1) }
                }
            }
        },
    ) { window, _ ->
        if (zoom.value != 1f && window.bars) {
            Surface(modifier = Modifier.align(Alignment.TopEnd).padding(top = 64.dp, end = Spacing.lg),
                color = ImageScrim, contentColor = Color.White, shape = AppShapes.pill) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${(zoom.value * 100).toInt()}%", modifier = Modifier.padding(start = Spacing.md))
                    Action(Icons.Filled.FitScreen, Res.string.desktop_zoom_reset) { zoom.scale(window, 1f) }
                }
            }
        }
    }
}

@Stable
private class DesktopZoom {
    var value by mutableFloatStateOf(1f)
        private set
    private var pan by mutableStateOf(Offset.Zero)
    private var previous = -1

    fun scale(window: ViewerSession, next: Float) {
        value = next.coerceIn(1f, 8f)
        if (value == 1f) pan = Offset.Zero
        if (previous >= 0 && previous != window.position.currentPage) window.setZoomed(previous, false)
        previous = window.position.currentPage
        window.setZoomed(previous, value > 1f)
    }

    @Composable
    fun Page(
        window: ViewerSession, page: ViewerPage, isCurrent: Boolean, tapPaging: Boolean,
        content: @Composable (Modifier) -> Unit,
    ) {
        Box(Modifier.fillMaxSize().clipToBounds().contextMenu(isCurrent, window::showMenu)
            .pointerInput(page) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Scroll) continue
                        val change = event.changes.firstOrNull() ?: continue
                        if (change.scrollDelta.y != 0f) {
                            scale(window, if (change.scrollDelta.y < 0f) value * 1.15f else value / 1.15f)
                            change.consume()
                        }
                    }
                }
            }.pointerInput(page, window, tapPaging, isCurrent) {
                detectTapGestures(
                    onDoubleTap = { scale(window, if (value > 1f) 1f else 2f) },
                    onLongPress = { window.showMenu() },
                    onTap = { point ->
                        window.tap(point.x, size.width, tapPaging && value == 1f && page.size > 1)
                    },
                )
            }.pointerInput(page, value > 1f) {
                if (value > 1f) detectTransformGestures { _, offset, factor, _ ->
                    scale(window, value * factor)
                    val x = size.width * (value - 1f) / 2
                    val y = size.height * (value - 1f) / 2
                    pan = Offset((pan.x + offset.x).coerceIn(-x, x), (pan.y + offset.y).coerceIn(-y, y))
                }
            }) {
            val canvas = Modifier.fillMaxSize().graphicsLayer {
                if (isCurrent) {
                    scaleX = value
                    scaleY = value
                    translationX = pan.x
                    translationY = pan.y
                }
            }
            content(canvas)
        }
    }
}

@Composable
internal fun AnimatedWork(work: Work, playing: Boolean, modifier: Modifier, inViewer: Boolean = true) {
    val app = LocalApp.current
    val loader = LocalArtwork.current
    AnimationPlayer(
        key = work.id to loader,
        playing = playing,
        modifier = modifier,
        load = { loader.animation(app.catalog.animation(work.id)) },
        contentDescription = work.title,
        loading = { if (inViewer) UgoiraLoading() else Feedback(Res.string.viewer_hint_ugoira, loading = true) },
        failed = { retry -> Feedback(Res.string.viewer_msg_ugoira_load_failed, retry = retry) },
    )
}
