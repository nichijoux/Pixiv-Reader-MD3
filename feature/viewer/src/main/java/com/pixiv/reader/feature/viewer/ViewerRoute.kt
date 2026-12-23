package com.pixiv.reader.feature.viewer

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.network.download.UgoiraExportFormat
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
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.component.image.UgoiraPlayer
import com.pixiv.reader.core.ui.component.image.ZoomableImage
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.LocalVolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.input.PixivBottomSheet
import com.pixiv.reader.core.ui.component.input.PixivSheetHeader
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.SystemBarsEffect
import com.pixiv.reader.core.ui.theme.ViewerScrim
import kotlin.math.abs
import kotlinx.coroutines.launch

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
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
    val scope = rememberCoroutineScope()
    val volumeKeyDispatcher = LocalVolumeKeyDispatcher.current

    // 初始页在 pages 加载前 pageCount 可能为 1，直接传 initialPage>0 会越界崩溃；
    // 因此从第 0 页开始，待 pages 就绪后再滚动到目标页（钳制在合法范围）。
    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { pages.size.coerceAtLeast(1) },
    )
    val listState = rememberLazyListState()
    // 跨方向同步当前页码：初始打开定位 initialPage，页内切浏览方向保持同一页
    var syncedPage by remember { mutableIntStateOf(viewModel.initialPage) }
    var initializedPosition by remember { mutableStateOf(false) }
    // 按页索引集合追踪放大态，避免相邻预组合页覆写全局布尔值导致翻页与缩放手势打架
    var zoomedPages by remember(illust?.id, orientation) { mutableStateOf<Set<Int>>(emptySet()) }
    val anyZoomed = (if (orientation == ViewerOrientation.SEAMLESS) 0 else pagerState.currentPage) in zoomedPages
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
    // 无缝竖向取最靠近视口垂直中心的页（短横图混排更准确），其余取 pager 当前页
    val currentIndex by remember(orientation, pages.size) {
        derivedStateOf {
            val maxIndex = (pages.size - 1).coerceAtLeast(0)
            if (orientation == ViewerOrientation.SEAMLESS) {
                val layoutInfo = listState.layoutInfo
                val visible = layoutInfo.visibleItemsInfo
                val centered = if (visible.isEmpty()) {
                    listState.firstVisibleItemIndex
                } else {
                    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                    visible.minByOrNull { item ->
                        abs((item.offset + item.size / 2) - viewportCenter)
                    }?.index ?: listState.firstVisibleItemIndex
                }
                centered.coerceIn(0, maxIndex)
            } else {
                pagerState.currentPage.coerceIn(0, maxIndex)
            }
        }
    }
    LaunchedEffect(pages.size, orientation) {
        if (pages.isNotEmpty()) {
            val target = (if (initializedPosition) syncedPage else viewModel.initialPage).coerceIn(0, pages.size - 1)
            initializedPosition = true
            syncedPage = target
            if (orientation == ViewerOrientation.SEAMLESS) {
                listState.scrollToItem(target)
            } else {
                pagerState.scrollToPage(target)
            }
        }
    }
    LaunchedEffect(currentIndex, initializedPosition) {
        if (initializedPosition && pages.isNotEmpty()) {
            syncedPage = currentIndex
        }
    }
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

    val currentIndexState by rememberUpdatedState(currentIndex)
    val orientationState by rememberUpdatedState(orientation)
    DisposableEffect(volumeKeyDispatcher, volumeKeyPaging, isGif, pages.size, activeOverlay, bookmarkEditorOpen) {
        val enabled = volumeKeyDispatcher != null &&
            volumeKeyPaging &&
            !isGif &&
            pages.size > 1 &&
            activeOverlay == null &&
            !bookmarkEditorOpen
        if (!enabled) {
            onDispose {}
        } else {
            val unregister = volumeKeyDispatcher.register { keyCode ->
                val cur = currentIndexState
                when (keyCode) {
                    AndroidKeyEvent.KEYCODE_VOLUME_DOWN -> {
                        if (cur + 1 < pages.size) {
                            val target = cur + 1
                            scope.launch {
                                if (orientationState == ViewerOrientation.SEAMLESS) {
                                    listState.animateScrollToItem(target)
                                } else {
                                    pagerState.animateScrollToPage(target)
                                }
                            }
                        }
                        true
                    }
                    AndroidKeyEvent.KEYCODE_VOLUME_UP -> {
                        if (cur > 0) {
                            val target = cur - 1
                            scope.launch {
                                if (orientationState == ViewerOrientation.SEAMLESS) {
                                    listState.animateScrollToItem(target)
                                } else {
                                    pagerState.animateScrollToPage(target)
                                }
                            }
                        }
                        true
                    }
                    else -> false
                }
            }
            onDispose { unregister() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ViewerScrim.copy(alpha = pull.scrimAlpha))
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
                    Key.DirectionRight, Key.PageDown, Key.Spacebar -> {
                        if (!isGif && pages.size > 1 && currentIndex + 1 < pages.size) {
                            scope.launch {
                                if (orientation == ViewerOrientation.SEAMLESS) {
                                    listState.animateScrollToItem(currentIndex + 1)
                                } else {
                                    pagerState.animateScrollToPage(currentIndex + 1)
                                }
                            }
                            true
                        } else false
                    }
                    Key.DirectionLeft, Key.PageUp -> {
                        if (!isGif && pages.size > 1 && currentIndex > 0) {
                            scope.launch {
                                if (orientation == ViewerOrientation.SEAMLESS) {
                                    listState.animateScrollToItem(currentIndex - 1)
                                } else {
                                    pagerState.animateScrollToPage(currentIndex - 1)
                                }
                            }
                            true
                        } else false
                    }
                    Key.O -> {
                        if (!isGif) {
                            viewModel.toggleOriginal()
                            true
                        } else false
                    }
                    else -> false
                }
            },
    ) {
        if (illust == null && isLoading) {
            LoadingBox()
        } else if (illust == null && loadError != null) {
            ErrorBox(message = loadError, onRetry = viewModel::load)
        } else {
            Box(
                modifier = Modifier.fillMaxSize().then(pull.modifier),
            ) {
                if (isGif) {
                    // UgoiraPlayer 自身不消费点击，需外层包一层才能切工具栏与长按唤出快捷菜单
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = { barsVisible = !barsVisible },
                                    onLongPress = {
                                        haptic(PixivHaptics.HapticCue.GESTURE_START)
                                        barsVisible = true
                                        activeOverlay = ViewerOverlay.MENU
                                    },
                                )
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
                                loadingContent = {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                    ) {
                                        @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                                        LoadingIndicator(color = Color.White.copy(alpha = 0.85f))
                                        Text(
                                            text = stringResource(R.string.viewer_ugoira_loading),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.8f),
                                        )
                                    }
                                },
                            )
                        }
                    }
                } else {
                    // 默认 Fit 完整展示（相册标准：黑边只在图片比例 ≠ 屏幕比例时出现），
                    // 缩放手势由 telephoto 处理
                    val pageContent: @Composable (Int) -> Unit = { index ->
                        val page = pages.getOrNull(index)
                        if (page != null) {
                            ZoomableImage(
                                model = if (isOriginal) {
                                    page.originalUrl ?: page.displayUrl
                                } else {
                                    page.displayUrl
                                },
                                placeholderModel = if (isOriginal) page.displayUrl else null,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                onZoomChanged = { zoomed ->
                                    zoomedPages = if (zoomed) zoomedPages + index else zoomedPages - index
                                },
                                onTapAt = { offset, size ->
                                    val canTapPage = tapPaging && !anyZoomed && pages.size > 1 && size.width > 0
                                    when {
                                        canTapPage && offset.x < size.width * 0.28f -> {
                                            if (barsVisible) barsVisible = false
                                            else if (currentIndex > 0) scope.launch { pagerState.animateScrollToPage(currentIndex - 1) }
                                        }
                                        canTapPage && offset.x > size.width * 0.72f -> {
                                            if (barsVisible) barsVisible = false
                                            else if (currentIndex + 1 < pages.size) scope.launch { pagerState.animateScrollToPage(currentIndex + 1) }
                                        }
                                        else -> barsVisible = !barsVisible
                                    }
                                },
                                onLongClick = {
                                    haptic(PixivHaptics.HapticCue.GESTURE_START)
                                    barsVisible = true
                                    activeOverlay = ViewerOverlay.MENU
                                },
                            )
                        }
                    }
                    when (orientation) {
                        ViewerOrientation.SEAMLESS -> SeamlessWebtoonViewer(
                            illustKey = illust?.id ?: 0L,
                            pages = pages,
                            isOriginal = isOriginal,
                            state = listState,
                            onPageSizeResolved = viewModel::onPageSizeResolved,
                            onToggleBars = { barsVisible = !barsVisible },
                            onZoomChanged = { zoomedPages = if (it) setOf(0) else emptySet() },
                            onLongClick = {
                                haptic(PixivHaptics.HapticCue.GESTURE_START)
                                barsVisible = true
                                activeOverlay = ViewerOverlay.MENU
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                        ViewerOrientation.VERTICAL -> VerticalPager(
                            state = pagerState,
                            userScrollEnabled = !anyZoomed,
                            // 预组合相邻页：翻页前邻图已在加载，滑动即显
                            beyondViewportPageCount = 1,
                            modifier = Modifier.fillMaxSize(),
                        ) { index -> pageContent(index) }
                        ViewerOrientation.HORIZONTAL -> HorizontalPager(
                            state = pagerState,
                            userScrollEnabled = !anyZoomed,
                            // 预组合相邻页：翻页前邻图已在加载，滑动即显
                            beyondViewportPageCount = 1,
                            modifier = Modifier.fillMaxSize(),
                        ) { index -> pageContent(index) }
                    }
                }
            }
        }

        val showBars = barsVisible && !pull.dragging
        val hasMultiPage = pages.size > 1 && !isGif
        LaunchedEffect(showBars, hasMultiPage, activeOverlay, bookmarkEditorOpen) {
            if (!showBars || !hasMultiPage || activeOverlay != null || bookmarkEditorOpen) {
                scrubberExpanded = false
            }
        }
        val motion = MaterialTheme.motionScheme
        ViewerChrome(
            illustId = illust?.id ?: 0L,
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
            onJumpToPage = { target ->
                syncedPage = target
                scope.launch {
                    if (orientation == ViewerOrientation.SEAMLESS) listState.scrollToItem(target)
                    else pagerState.scrollToPage(target)
                }
            },
            onOrientation = viewModel::setViewerOrientation,
            onTapPaging = viewModel::setTapPaging,
            onVolumeKeyPaging = viewModel::setVolumeKeyPaging,
            preview = { index ->
                val page = pages.getOrNull(index)
                PixivImage(
                    url = page?.displayUrl ?: page?.originalUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            },
            menuExtras = {
                val url = pages.getOrNull(currentIndex)?.let { it.displayUrl ?: it.originalUrl }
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
        ViewerOverlay.WALLPAPER_CONFIRM -> ConfirmDialog(
            title = stringResource(R.string.viewer_wallpaper_confirm_title),
            message = stringResource(R.string.viewer_wallpaper_confirm_message),
            confirmText = stringResource(R.string.viewer_cd_set_wallpaper),
            onConfirm = {
                activeOverlay = null
                pages.getOrNull(currentIndex)?.let(viewModel::wallpaper)
            },
            onDismiss = { activeOverlay = null },
            variant = ConfirmDialogVariant.NEUTRAL,
        )

        ViewerOverlay.GIF_EXPORT -> PixivBottomSheet(
            onDismissRequest = { activeOverlay = null },
            skipPartiallyExpanded = false,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lgPlus)
                    .padding(bottom = Spacing.lgPlus),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                PixivSheetHeader(
                    title = stringResource(R.string.viewer_gif_export_title),
                    icon = Icons.Filled.Gif,
                    accent = SettingAccentViolet,
                )
                GIF_EXPORT_OPTIONS.forEach { opt ->
                    GifExportOption(
                        icon = opt.icon,
                        accent = opt.accent,
                        title = stringResource(opt.titleRes),
                        subtitle = stringResource(opt.descRes),
                    ) {
                        activeOverlay = null
                        viewModel.downloadGif(opt.format)
                    }
                }
            }
        }

        ViewerOverlay.MENU, null -> Unit
    }
}

private data class GifExportOptionSpec(
    val format: UgoiraExportFormat,
    val icon: ImageVector,
    val accent: Color,
    val titleRes: Int,
    val descRes: Int,
)

private val GIF_EXPORT_OPTIONS = listOf(
    GifExportOptionSpec(UgoiraExportFormat.GIF, Icons.Filled.Gif, SettingAccentViolet, R.string.viewer_gif_export_gif, R.string.viewer_gif_export_gif_desc),
    GifExportOptionSpec(UgoiraExportFormat.MP4, Icons.Filled.Videocam, SettingAccentBlue, R.string.viewer_gif_export_mp4, R.string.viewer_gif_export_mp4_desc),
    GifExportOptionSpec(UgoiraExportFormat.ZIP, Icons.Filled.FolderZip, SettingAccentTeal, R.string.viewer_gif_export_zip, R.string.viewer_gif_export_zip_desc),
)

private enum class ViewerOverlay {
    MENU,
    GIF_EXPORT,
    WALLPAPER_CONFIRM,
}

@Composable
private fun GifExportOption(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction)
            .clip(AppShapes.card)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
            ) {
                haptic(PixivHaptics.HapticCue.SELECT)
                onClick()
            }
            .padding(horizontal = Spacing.sm, vertical = Spacing.smPlus),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        AccentIconBadge(
            icon = icon,
            accent = accent,
            size = Sizes.s40,
            cornerRadius = 12.dp,
            iconSize = Sizes.s20,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
