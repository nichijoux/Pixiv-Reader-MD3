package com.pixiv.reader.feature.viewer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.network.ugoira.UgoiraState
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.component.detail.ReverseSearchMenuItems
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.image.PageMeasurements
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.component.image.UgoiraLoading
import com.pixiv.reader.core.ui.component.image.UgoiraPlayer
import com.pixiv.reader.core.ui.component.image.ZoomableImage
import com.pixiv.reader.core.ui.component.input.VolumeKeyPaging
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.SystemBarsEffect

@Composable
fun ViewerRoute(
    onBack: () -> Unit,
    viewModel: ViewerViewModel = hiltViewModel(),
) {
    val illust by viewModel.illust.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val loadError by viewModel.loadError.collectAsStateWithLifecycle()
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val ugoiraState by viewModel.ugoiraState.collectAsStateWithLifecycle()
    val isGif = ugoiraState.isUgoira
    val ugoiraFrames = (ugoiraState as? UgoiraState.Ready)?.frames.orEmpty()
    val bookmarkState by viewModel.bookmarkState.collectAsStateWithLifecycle()
    val isBookmarked = bookmarkState.isOn
    val isOriginal by viewModel.isOriginal.collectAsStateWithLifecycle()
    val orientation by viewModel.viewerOrientation.collectAsStateWithLifecycle()
    val volumeKeyPaging by viewModel.volumeKeyPaging.collectAsStateWithLifecycle()
    val tapPaging by viewModel.tapPaging.collectAsStateWithLifecycle()
    val gestureHintComplete by viewModel.gestureHintComplete.collectAsStateWithLifecycle()
    val haptic = rememberHapticCue()
    val bookmarkEditorOpen by viewModel.bookmarkEditor.isOpen.collectAsStateWithLifecycle()
    val editorSaving by viewModel.isEditorSaving.collectAsStateWithLifecycle()
    val position = rememberViewerPosition(viewModel, viewModel.initialPage, pages.size, orientation)
    val currentIndex = position.currentPage
    val measurements = remember(viewModel) { PageMeasurements() }
    val selected = ViewerSelection(illust?.id ?: 0L, pages.size, isGif, offline = false)
    // 按页索引集合追踪放大态，避免相邻预组合页覆写全局布尔值导致翻页与缩放手势打架
    var zoomedPages by remember(illust?.id, orientation) { mutableStateOf<Set<Int>>(emptySet()) }
    val anyZoomed = (if (position.seamless) 0 else currentIndex) in zoomedPages
    var activeOverlay by remember { mutableStateOf<ViewerOverlay?>(null) }
    // 仅单击图片区切换显隐，滑动翻页不影响
    var barsVisible by remember { mutableStateOf(true) }
    var scrubberExpanded by remember(illust?.id) { mutableStateOf(false) }
    BackHandler {
        if (scrubberExpanded) {
            scrubberExpanded = false
        } else {
            onBack()
        }
    }
    SystemBarsEffect(darkIcons = false, visible = barsVisible)
    fun showMenu() {
        haptic(PixivHaptics.HapticCue.GESTURE_START)
        barsVisible = true
        activeOverlay = ViewerOverlay.MENU
    }
    val toggleBars = { barsVisible = !barsVisible }
    val onDownloadCurrent: () -> Unit = {
        if (isGif) {
            activeOverlay = ViewerOverlay.GIF_EXPORT
        } else {
            activeOverlay = null
            viewModel.download(currentIndex)
        }
    }
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    val pullDismissEnabled = !anyZoomed &&
        activeOverlay == null &&
        !bookmarkEditorOpen &&
        (isGif || orientation == ViewerOrientation.HORIZONTAL || pages.size <= 1)
    val pull = rememberViewerPull(pullDismissEnabled, onBack)

    VolumeKeyPaging(
        enabled = volumeKeyPaging && selected.multiple &&
            activeOverlay == null && !bookmarkEditorOpen,
    ) { forward ->
        position.step(if (forward) 1 else -1)
    }

    ViewerFrame(
        pull = pull,
        modifier = Modifier
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        when {
                            activeOverlay != null -> activeOverlay = null
                            scrubberExpanded -> scrubberExpanded = false
                            else -> onBack()
                        }
                        true
                    }
                    Key.DirectionRight, Key.PageDown, Key.Spacebar -> !isGif && position.step(1)
                    Key.DirectionLeft, Key.PageUp -> !isGif && position.step(-1)
                    Key.O -> {
                        if (!isGif) {
                            viewModel.toggleOriginal()
                            true
                        } else false
                    }
                    else -> false
                }
            },
        content = {
            if (illust == null && isLoading) {
                LoadingBox()
            } else if (illust == null && loadError != null) {
                ErrorBox(message = loadError, onRetry = viewModel::load)
            } else if (isGif) {
                Box(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTapGestures(onTap = { toggleBars() }, onLongPress = { showMenu() })
                    },
                ) {
                    if (ugoiraState is UgoiraState.Failed) {
                        ErrorBox(
                            message = stringResource(R.string.viewer_msg_ugoira_load_failed),
                            onRetry = viewModel::load,
                        )
                    } else {
                        UgoiraPlayer(
                            frames = ugoiraFrames,
                            modifier = Modifier.fillMaxSize(),
                            loadingContent = { UgoiraLoading() },
                        )
                    }
                }
            } else {
                ViewerPages(
                    position = position,
                    zoomed = anyZoomed,
                    strip = { state ->
                        SeamlessWebtoonViewer(
                            illustKey = illust?.id ?: 0L,
                            pages = pages,
                            isOriginal = isOriginal,
                            state = state,
                            measurements = measurements,
                            onToggleBars = toggleBars,
                            onZoomChanged = { zoomedPages = if (it) setOf(0) else emptySet() },
                            onLongClick = ::showMenu,
                            modifier = Modifier.fillMaxSize(),
                        )
                    },
                ) { index, _ ->
                    val page = pages.getOrNull(index) ?: return@ViewerPages
                    ZoomableImage(
                        model = page.image(isOriginal),
                        placeholderModel = if (isOriginal) page.displayUrl else null,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        onZoomChanged = { zoomed ->
                            zoomedPages = if (zoomed) zoomedPages + index else zoomedPages - index
                        },
                        onTapAt = { offset, size ->
                            position.tap(offset.x, size.width, tapPaging && !anyZoomed, barsVisible, toggleBars)
                        },
                        onLongClick = ::showMenu,
                    )
                }
            }
        },
    ) {
        val showBars = barsVisible && !pull.dragging
        val hasMultiPage = selected.multiple
        LaunchedEffect(showBars, hasMultiPage, activeOverlay, bookmarkEditorOpen) {
            if (!showBars || !hasMultiPage || activeOverlay != null || bookmarkEditorOpen) {
                scrubberExpanded = false
            }
        }
        val motion = MaterialTheme.motionScheme
        ViewerChrome(
            illustId = selected.id,
            title = illust?.title.orEmpty(),
            currentIndex = currentIndex,
            pageCount = pages.size,
            showBars = showBars,
            menuExpanded = activeOverlay == ViewerOverlay.MENU,
            scrubberExpanded = scrubberExpanded,
            isBookmarked = isBookmarked,
            isOriginal = isOriginal,
            isGif = isGif,
            orientation = orientation,
            tapPaging = tapPaging,
            volumeKeyPaging = volumeKeyPaging,
            onBack = onBack,
            onOpenMenu = { activeOverlay = ViewerOverlay.MENU },
            onDismissMenu = { activeOverlay = null },
            onToggleScrubber = { scrubberExpanded = !scrubberExpanded },
            onBookmark = viewModel::toggleBookmark,
            onEditBookmark = { viewModel.bookmarkEditor.open() },
            onDownloadCurrent = onDownloadCurrent,
            onWallpaper = { if (!isGif) activeOverlay = ViewerOverlay.WALLPAPER_CONFIRM },
            onOriginal = viewModel::toggleOriginal,
            onJumpToPage = { page -> selected.page(page)?.let { position.jump(it) } },
            remoteActions = selected.remoteActions,
            canWallpaper = selected.wallpaper(pages.getOrNull(currentIndex)?.image(true) != null),
            onOrientation = viewModel::setViewerOrientation,
            onTapPaging = viewModel::setTapPaging,
            onVolumeKeyPaging = viewModel::setVolumeKeyPaging,
            preview = { index ->
                val page = pages.getOrNull(index)
                PixivImage(
                    url = page?.image(preferOriginal = false),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            },
            menuExtras = {
                val url = pages.getOrNull(currentIndex)?.image(preferOriginal = false)
                    ?: illust?.image_urls?.large ?: illust?.image_urls?.medium
                ReverseSearchMenuItems(imageUrl = url, onDismiss = { activeOverlay = null })
            },
        )

        val controlsPadding = if (scrubberExpanded) 152.dp else 100.dp
        val showGestureHint = !gestureHintComplete &&
            !isLoading &&
            loadError == null &&
            (pages.isNotEmpty() || isGif) &&
            activeOverlay == null &&
            !bookmarkEditorOpen
        val notificationBottomPadding by animateDpAsState(
            targetValue = if (showGestureHint) controlsPadding + 168.dp else controlsPadding,
            animationSpec = motion.fastEffectsSpec(),
            label = "viewerNotificationBottom",
        )
        ViewerGestureHints(
            showGestureHint, isGif, pages.size, orientation, scrubberExpanded, viewModel::dismissGestureHint,
        )

        NotificationHost(
            state = notificationHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(
                    start = Spacing.xl,
                    end = Spacing.xl,
                    bottom = notificationBottomPadding.coerceAtLeast(0.dp),
                ),
        )
    }

    BookmarkEditSheet(
        editor = viewModel.bookmarkEditor,
        saving = editorSaving,
        onConfirm = viewModel::saveBookmarkEditor,
    )

    when (activeOverlay) {
        ViewerOverlay.WALLPAPER_CONFIRM -> WallpaperConfirmDialog(
            onConfirm = {
                activeOverlay = null
                pages.getOrNull(currentIndex)?.let(viewModel::wallpaper)
            },
            onDismiss = { activeOverlay = null },
        )
        ViewerOverlay.GIF_EXPORT -> GifExportSheet(
            onDismiss = { activeOverlay = null },
            onExport = viewModel::downloadGif,
        )
        ViewerOverlay.MENU, null -> Unit
    }
}

private enum class ViewerOverlay {
    MENU,
    GIF_EXPORT,
    WALLPAPER_CONFIRM,
}
