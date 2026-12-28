package com.pixiv.reader.feature.viewer

import com.pixiv.reader.shared.design.LocalReaderTours
import com.pixiv.reader.shared.design.LocalSaveSettings
import com.pixiv.reader.core.common.config.Tour
import com.pixiv.reader.shared.design.LocalDeviceSettings
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.datastore.ViewerSettings
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot as SettingsChange
import com.pixiv.reader.core.ui.component.actions.QuickBookmarks
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.common.media.LocalImagePages
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.ui.component.image.*
import com.pixiv.reader.core.ui.component.input.VolumeKeyPaging
import com.pixiv.reader.shared.Work

@Composable
fun currentViewerSettings(): ViewerSettings {
    val settings = LocalDeviceSettings.current.values
    val unmetered = LocalIllustDisplayConfig.current.isUnmeteredNetwork
    return remember(settings, unmetered) { settings.viewer(unmetered) }
}

@Composable
fun ViewerSurface(
    contentKey: Any,
    pages: List<ViewerPage>,
    start: Int,
    settings: ViewerSettings,
    bookmarks: QuickBookmarks,
    bookmarkFailed: (Throwable) -> Unit,
    onBack: () -> Unit,
    onDownload: (Work, Int?, UgoiraExportFormat?) -> Unit,
    onWallpaper: ((String) -> Unit)?,
    page: @Composable (ViewerPage, ViewerSession, original: Boolean, current: Boolean) -> Unit,
    strip: @Composable (ViewerPage, Boolean, Boolean, Float, Int, (Int, Int) -> Unit, ViewerSession) -> Unit,
    preview: @Composable (ViewerPage) -> Unit,
    menuExtras: @Composable (ViewerSession, ViewerPage) -> Unit,
    shown: (Work) -> Work = { it },
    bookmarkSaved: () -> Unit = {},
    local: LocalImagePages? = null,
    volumeSupported: Boolean = false,
    exportOriginal: Boolean = false,
    onOpenOnline: ((Work) -> Unit)? = null,
    onOriginal: (Boolean) -> Unit = {},
    onSettled: suspend (ViewerPage) -> Unit = {},
    input: @Composable (ViewerSession, ViewerPage) -> Modifier = { _, _ -> Modifier },
    stripInput: @Composable (ViewerSession) -> Modifier = { Modifier },
    overlay: @Composable BoxScope.(ViewerSession, Boolean) -> Unit = { _, _ -> },
) {
    val (orientation, tapPaging, volumePaging, display) = settings
    val tours = LocalReaderTours.current
    val saveSettings = LocalSaveSettings.current
    val window = rememberViewerSession(contentKey, start, pages.size, orientation)
    val position = window.position
    val measurements = remember(contentKey) { PageMeasurements() }
    val index = position.currentPage
    val visible = pages.getOrNull(index) ?: return
    val work = shown(visible.work)
    val editorOpen = bookmarks.isOpen
    if (editorOpen) bookmarks.Sheet(bookmarkFailed, bookmarkSaved)
    val animated = visible.animated
    val first = index - visible.page
    val selected = remember(work.id, visible.size, animated, local != null, first) {
        ViewerSelection(work.id, visible.size, animated, local != null, first)
    }
    var manualOriginal by rememberSaveable(contentKey) { mutableStateOf<Boolean?>(null) }
    val original = display.shouldUseOriginalDetail(manualOriginal)
    val toggleOriginal = {
        manualOriginal = !original
        onOriginal(!original)
    }
    LaunchedEffect(window, work.key) {
        window.playing = true
        window.exporting = false
        window.scrubber = false
    }
    val free = window.unobstructed && !editorOpen
    val pull = rememberViewerPull(
        !window.zoomed && free && !position.seamless &&
            (animated || orientation == ViewerOrientation.HORIZONTAL || pages.size <= 1),
        onBack,
    )
    VolumeKeyPaging(volumePaging && selected.multiple && free) { forward ->
        position.step(if (forward) 1 else -1)
    }
    val shortcuts = input(window, visible).onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown || editorOpen || window.wallpaper != null || window.exporting) {
            return@onPreviewKeyEvent false
        }
        when {
            event.key == Key.Escape -> { window.back(onBack); true }
            window.menu -> false
            event.key == Key.DirectionRight || event.key == Key.PageDown -> position.step(1)
            event.key == Key.DirectionLeft || event.key == Key.PageUp -> position.step(-1)
            event.key == Key.Spacebar && !animated -> position.step(1)
            event.key == Key.O && !animated && local == null -> { toggleOriginal(); true }
            else -> false
        }
    }

    ViewerFrame(pull, shortcuts.focusable(), content = {
        window.DisplayPages(pages, onBack, skipInitial = false, save = { onSettled(pages[it]) }, strip = { state ->
            ZoomableVerticalCanvas(
                contentKey = contentKey,
                state = state,
                onToggleChrome = window::toggleBars,
                onZoomChanged = { window.setZoomed(0, it) },
                onLongClick = window::showMenu,
                modifier = Modifier.fillMaxSize().then(stripInput(window)),
            ) {
                items(pages.size, key = { it }) { i ->
                    val item = pages[i]
                    val id = ImagePageId(item.work.id, item.localSlot ?: item.page, item.image(original))
                    val fallback = resolveFallbackAspectRatio(item.work.width, item.work.height)
                    val ratio = measurements.stripRatio(id, item.info.width, item.info.height, fallback)
                    val number = local?.number(item.page) ?: item.page + 1
                    strip(item, original, i == index, ratio, number, { w, h -> measurements.record(id, w, h) }, window)
                }
            }
        }) { i, current -> page(pages[i], window, original, current) }
    }) {
        val showBars = window.bars && !pull.dragging
        LaunchedEffect(showBars, selected.multiple, free) {
            if (!showBars || !selected.multiple || !free) window.scrubber = false
        }
        ViewerChrome(
            illustId = selected.id,
            title = work.title,
            currentIndex = visible.page,
            pageCount = visible.size,
            showBars = showBars,
            menuExpanded = window.menu,
            scrubberExpanded = window.scrubber,
            isBookmarked = if (local == null) bookmarks.bookmarked(work) else work.bookmarked,
            isOriginal = original,
            isGif = animated,
            orientation = orientation,
            tapPaging = tapPaging,
            volumeKeyPaging = volumePaging,
            onBack = onBack,
            onOpenMenu = window::showMenu,
            onDismissMenu = window::dismissMenu,
            onToggleScrubber = { window.scrubber = !window.scrubber },
            onBookmark = { bookmarks.toggle(work, bookmarkFailed) },
            onEditBookmark = { bookmarks.open(work, work.bookmarked) },
            onDownloadCurrent = {
                window.dismissMenu()
                if (animated) window.exporting = true else onDownload(work, visible.page, null)
            },
            onWallpaper = { window.wallpaper = visible.image(true) },
            onOriginal = toggleOriginal,
            onJumpToPage = { selected.page(it)?.let { absolute -> position.jump(absolute) } },
            onOrientation = { saveSettings(SettingsChange(viewerOrientation = it.value)) },
            onTapPaging = { saveSettings(SettingsChange(viewerTapPaging = it)) },
            onVolumeKeyPaging = if (volumeSupported) ({ saveSettings(SettingsChange(viewerVolumeKeyPaging = it)) }) else null,
            offlinePages = local,
            remoteActions = selected.remoteActions && work.isImage,
            canWallpaper = selected.wallpaper(onWallpaper != null && visible.image(true) != null),
            onOpenOnline = if (local != null && work.isImage && work.id > 0 && onOpenOnline != null) ({
                onOpenOnline(work)
            }) else null,
            preview = { relative ->
                selected.page(relative)?.let { absolute -> pages.getOrNull(absolute)?.let { preview(it) } }
            },
            menuExtras = { menuExtras(window, visible) },
        )
        val hints = tours.visible(Tour.VIEWER) && free && !pull.dragging
        ViewerGestureHints(hints, animated, visible.size, orientation, window.scrubber) { tours.finish(Tour.VIEWER) }
        overlay(window, hints)
    }

    window.wallpaper?.let { url ->
        WallpaperConfirmDialog(
            onConfirm = { window.wallpaper = null; onWallpaper?.invoke(url) },
            onDismiss = { window.wallpaper = null },
        )
    }
    if (window.exporting) GifExportSheet(
        onDismiss = { window.exporting = false },
        onExport = { onDownload(work, null, it) },
        onOriginal = if (exportOriginal) ({ onDownload(work, null, null) }) else null,
    )
}
