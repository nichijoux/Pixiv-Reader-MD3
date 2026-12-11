package com.pixiv.reader.feature.viewer

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ViewStream
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.abs
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.ugoira.UgoiraState
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.component.detail.ReverseSearchMenuItems
import com.pixiv.reader.core.ui.component.detail.rememberFavoriteBounceScale
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.component.image.UgoiraPlayer
import com.pixiv.reader.core.ui.component.image.ZoomableImage
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.LocalVolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.input.PillSelectSectionHeader
import com.pixiv.reader.core.ui.component.layout.ExpandableBottomPanel
import com.pixiv.reader.core.ui.component.layout.ExpandablePanelTriggerButton
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Sizes
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import kotlinx.coroutines.launch
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.ViewerScrim
import com.pixiv.reader.core.ui.theme.extendedColors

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
    val anyZoomed = zoomedPages.isNotEmpty()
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
    // 全屏沉浸：工具栏收起时联动隐藏系统状态栏与导航栏，退出时恢复
    val view = LocalView.current
    LaunchedEffect(barsVisible) {
        val window = (view.context as? ComponentActivity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (barsVisible) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(view) {
        onDispose {
            val window = (view.context as? ComponentActivity)?.window ?: return@onDispose
            WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
        }
    }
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
            pages.getOrNull(currentIndex)?.let(viewModel::download)
        }
    }
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    val dismissVelocityPx = with(density) { 900.dp.toPx() }
    val dismissOffsetY = remember { Animatable(0f) }
    var isDraggingToDismiss by remember { mutableStateOf(false) }
    val onBackState by rememberUpdatedState(onBack)
    val pullDismissEnabled = !anyZoomed &&
        activeOverlay == null &&
        !bookmarkEditorOpen &&
        (isGif || orientation == ViewerOrientation.HORIZONTAL || pages.size <= 1)

    LaunchedEffect(pullDismissEnabled) {
        if (!pullDismissEnabled && (isDraggingToDismiss || dismissOffsetY.value != 0f)) {
            isDraggingToDismiss = false
            dismissOffsetY.snapTo(0f)
        }
    }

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

    val dismissProgress = computeDismissProgress(dismissOffsetY.value, dismissThresholdPx)
    val dismissScale = computeDismissScale(dismissProgress)
    val dismissScrimAlpha = computeDismissScrimAlpha(dismissProgress)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ViewerScrim.copy(alpha = dismissScrimAlpha))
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
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = dismissOffsetY.value
                        scaleX = dismissScale
                        scaleY = dismissScale
                    }
                    .pointerInput(pullDismissEnabled) {
                        if (!pullDismissEnabled) return@pointerInput
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var pointerId = down.id
                            var totalDx = 0f
                            var totalDy = 0f
                            var locked = false
                            var currentOffset = dismissOffsetY.value
                            val velocityTracker = VelocityTracker()
                            velocityTracker.addPosition(down.uptimeMillis, down.position)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    if (event.changes.size > 1) break
                                    val change = event.changes.firstOrNull { it.id == pointerId }
                                        ?: event.changes.firstOrNull()
                                        ?: break
                                    pointerId = change.id
                                    if (!change.pressed) {
                                        if (locked) {
                                            val velocityY = velocityTracker.calculateVelocity().y
                                            if (shouldDismissOnRelease(currentOffset, velocityY, dismissThresholdPx, dismissVelocityPx)) {
                                                isDraggingToDismiss = false
                                                onBackState()
                                            } else {
                                                isDraggingToDismiss = false
                                                scope.launch {
                                                    dismissOffsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                                }
                                            }
                                        }
                                        break
                                    }
                                    if (!locked && change.isConsumed) break
                                    val delta = change.positionChange()
                                    totalDx += delta.x
                                    totalDy += delta.y
                                    if (!locked) {
                                        if (abs(totalDx) > touchSlop && abs(totalDx) >= abs(totalDy)) break
                                        if (totalDy > touchSlop && totalDy > abs(totalDx) * 1.3f) {
                                            locked = true
                                            isDraggingToDismiss = true
                                        }
                                    }
                                    if (locked) {
                                        change.consume()
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        currentOffset = (currentOffset + delta.y).coerceAtLeast(0f)
                                        val snapTarget = currentOffset
                                        scope.launch { dismissOffsetY.snapTo(snapTarget) }
                                    }
                                }
                            } finally {
                                if (locked && isDraggingToDismiss) {
                                    isDraggingToDismiss = false
                                    scope.launch {
                                        dismissOffsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                    }
                                }
                            }
                        }
                    },
            ) {
                if (isGif) {
                    // UgoiraPlayer 自身不消费点击，需外层包一层才能切工具栏
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures { barsVisible = !barsVisible }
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
                                    Text(
                                        text = stringResource(R.string.viewer_ugoira_loading),
                                        color = Color.White.copy(alpha = 0.8f),
                                    )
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
                                onClick = { barsVisible = !barsVisible },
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

        val showBars = barsVisible && !isDraggingToDismiss
        val hasMultiPage = pages.size > 1 && !isGif
        LaunchedEffect(showBars, hasMultiPage, activeOverlay, bookmarkEditorOpen) {
            if (!showBars || !hasMultiPage || activeOverlay != null || bookmarkEditorOpen) {
                scrubberExpanded = false
            }
        }
        AnimatedVisibility(
            visible = showBars,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent),
                        ),
                    )
                    .statusBarsPadding()
                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.viewer_cd_back),
                        tint = Color.White
                    )
                }
                Text(
                    text = illust?.title.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                Box {
                    IconButton(onClick = { activeOverlay = ViewerOverlay.MENU }) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.viewer_cd_more),
                            tint = Color.White
                        )
                    }
                    DropdownMenu(
                        expanded = activeOverlay == ViewerOverlay.MENU,
                        onDismissRequest = { activeOverlay = null },
                        // 全 App 统一浮层：高圆角 + 抬高一层容器色
                        shape = AppShapes.large,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(if (isBookmarked) R.string.viewer_menu_unbookmark else R.string.viewer_menu_bookmark)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription = null,
                                )
                            },
                            onClick = { activeOverlay = null; viewModel.toggleBookmark() },
                        )
                        // 收藏设置：公开/私密 + 标签（弹层保存）
                        DropdownMenuItem(
                            text = { Text(stringResource(CoreUiR.string.bookmark_edit_title)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null) },
                            onClick = {
                                activeOverlay = null
                                viewModel.bookmarkEditor.open()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.viewer_menu_download_original)) },
                            leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                            onClick = onDownloadCurrent,
                        )
                        val reverseImageUrl = pages.getOrNull(currentIndex)?.let { it.displayUrl ?: it.originalUrl }
                            ?: illust?.image_urls?.large
                            ?: illust?.image_urls?.medium
                        ReverseSearchMenuItems(imageUrl = reverseImageUrl, onDismiss = { activeOverlay = null })
                        if (!isGif) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(vertical = Spacing.xs),
                            )
                            PillSelectSectionHeader(stringResource(R.string.viewer_menu_orientation_section))
                            VIEWER_ORIENTATION_OPTIONS.forEach { opt ->
                                val selected = orientation == opt.mode
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            imageVector = opt.icon,
                                            contentDescription = null,
                                            tint = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(Sizes.s18),
                                        )
                                    },
                                    text = {
                                        Text(
                                            text = stringResource(opt.labelRes),
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                    },
                                    trailingIcon = if (selected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(Sizes.s18),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        activeOverlay = null
                                        viewModel.setViewerOrientation(opt.mode)
                                    },
                                )
                            }
                            if (pages.size > 1) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.padding(vertical = Spacing.xs),
                                )
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = null,
                                            tint = if (volumeKeyPaging) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(Sizes.s18),
                                        )
                                    },
                                    text = {
                                        Text(
                                            text = stringResource(R.string.viewer_menu_volume_key_paging),
                                            fontWeight = if (volumeKeyPaging) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (volumeKeyPaging) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                    },
                                    trailingIcon = if (volumeKeyPaging) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(Sizes.s18),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        activeOverlay = null
                                        viewModel.setVolumeKeyPaging(!volumeKeyPaging)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showBars,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            if (pages.size > 1 && !isGif) {
                Row(
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(top = 52.dp)
                        .clip(CircleShape)
                        .background(ImageScrim)
                        .padding(horizontal = Spacing.md, vertical = Spacing.xsPlus),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${currentIndex + 1} / ${pages.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showBars,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.BottomCenter,
            ) {
                // 固定高度渐变垫底，避免展开进度面板或拖动缩略图预览时背景遮罩高度突变
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                            ),
                        )
                        .navigationBarsPadding()
                        .height(116.dp),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = Spacing.lg)
                        .padding(bottom = Spacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (hasMultiPage) {
                        ExpandableBottomPanel(
                            expanded = scrubberExpanded,
                            anchorPivotX = 0.88f,
                            modifier = Modifier
                                .widthIn(max = 312.dp)
                                .fillMaxWidth(),
                        ) {
                            ViewerPageScrubber(
                                currentIndex = currentIndex,
                                pages = pages,
                                onJumpToPage = { target ->
                                    syncedPage = target
                                    scope.launch {
                                        if (orientation == ViewerOrientation.SEAMLESS) {
                                            listState.scrollToItem(target)
                                        } else {
                                            pagerState.scrollToPage(target)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = Spacing.smPlus),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.padding(top = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
                    ) {
                        ViewerActionBar(
                            illustId = illust?.id ?: 0L,
                            isBookmarked = isBookmarked,
                            isGif = isGif,
                            isOriginal = isOriginal,
                            onBookmark = viewModel::toggleBookmark,
                            onDownload = onDownloadCurrent,
                            onWallpaper = { if (!isGif) activeOverlay = ViewerOverlay.WALLPAPER_CONFIRM },
                            onOriginal = viewModel::toggleOriginal,
                        )
                        if (hasMultiPage) {
                            ExpandablePanelTriggerButton(
                                expanded = scrubberExpanded,
                                onClick = { scrubberExpanded = !scrubberExpanded },
                                contentDescription = stringResource(
                                    if (scrubberExpanded) {
                                        R.string.viewer_cd_scrubber_collapse
                                    } else {
                                        R.string.viewer_cd_scrubber_expand
                                    },
                                ),
                                containerColor = ImageScrim,
                                expandedContainerColor = Color(0xD92C2C32),
                                contentColor = Color.White,
                                borderColor = Color.White.copy(alpha = 0.14f),
                                expandedBorderColor = Color.White.copy(alpha = 0.28f),
                                size = FloatingToolbarDefaults.ContainerSize,
                                shadowElevation = 0.dp,
                                collapsedContent = {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.LinearScale,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = "${currentIndex + 1}/${pages.size}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = Color.White.copy(alpha = 0.85f),
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        val notificationBottomPadding by animateDpAsState(
            targetValue = if (scrubberExpanded) 152.dp else 100.dp,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "viewerNotificationBottom",
        )
        NotificationHost(
            state = notificationHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(
                    start = Spacing.xl,
                    end = Spacing.xl,
                    bottom = notificationBottomPadding,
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
            variant = ConfirmDialogVariant.WARNING,
        )

        ViewerOverlay.GIF_EXPORT -> ModalBottomSheet(onDismissRequest = { activeOverlay = null }) {
            GIF_EXPORT_OPTIONS.forEach { opt ->
                GifExportOption(
                    icon = opt.icon,
                    title = stringResource(opt.titleRes),
                    subtitle = stringResource(opt.descRes),
                ) {
                    activeOverlay = null
                    viewModel.downloadGif(opt.format)
                }
            }
            Spacer(modifier = Modifier.navigationBarsPadding())
        }

        ViewerOverlay.MENU, null -> Unit
    }
}

private data class GifExportOptionSpec(
    val format: UgoiraExportFormat,
    val icon: ImageVector,
    val titleRes: Int,
    val descRes: Int,
)

private val GIF_EXPORT_OPTIONS = listOf(
    GifExportOptionSpec(UgoiraExportFormat.GIF, Icons.Filled.Gif, R.string.viewer_gif_export_gif, R.string.viewer_gif_export_gif_desc),
    GifExportOptionSpec(UgoiraExportFormat.MP4, Icons.Filled.Videocam, R.string.viewer_gif_export_mp4, R.string.viewer_gif_export_mp4_desc),
    GifExportOptionSpec(UgoiraExportFormat.ZIP, Icons.Filled.FolderZip, R.string.viewer_gif_export_zip, R.string.viewer_gif_export_zip_desc),
)

private enum class ViewerOverlay {
    MENU,
    GIF_EXPORT,
    WALLPAPER_CONFIRM,
}

@Composable
private fun GifExportOption(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.xl, vertical = Spacing.smPlus),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private data class ViewerOrientationOptionSpec(
    val mode: ViewerOrientation,
    val icon: ImageVector,
    val labelRes: Int,
)

private val VIEWER_ORIENTATION_OPTIONS = listOf(
    ViewerOrientationOptionSpec(ViewerOrientation.HORIZONTAL, Icons.Filled.SwapHoriz, R.string.viewer_orientation_horizontal),
    ViewerOrientationOptionSpec(ViewerOrientation.VERTICAL, Icons.Filled.SwapVert, R.string.viewer_orientation_vertical),
    ViewerOrientationOptionSpec(ViewerOrientation.SEAMLESS, Icons.Filled.ViewStream, R.string.viewer_orientation_seamless),
)

@Composable
private fun ViewerPageScrubber(
    currentIndex: Int,
    pages: List<IllustPageInfo>,
    onJumpToPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pageCount = pages.size
    val maxIndex = (pageCount - 1).coerceAtLeast(1)
    var draggingFraction by remember { mutableStateOf<Float?>(null) }
    val currentIdxState by rememberUpdatedState(currentIndex)
    val pageCountState by rememberUpdatedState(pageCount)
    val onJumpState by rememberUpdatedState(onJumpToPage)
    val shownFraction = (draggingFraction ?: (currentIndex.toFloat() / maxIndex)).coerceIn(0f, 1f)
    val shownIndex = scrubberPageIndex(shownFraction, pageCount)
    val labelStyle = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val previewWidth = 68.dp
            val previewHeight = 92.dp
            val maxOffset = (maxWidth - previewWidth).coerceAtLeast(0.dp)
            val offsetX = maxOffset * shownFraction
            androidx.compose.animation.AnimatedVisibility(
                visible = draggingFraction != null,
                enter = fadeIn() + scaleIn(initialScale = 0.88f),
                exit = fadeOut() + scaleOut(targetScale = 0.88f),
                modifier = Modifier
                    .padding(bottom = Spacing.sm)
                    .offset(x = offsetX),
            ) {
                val previewPage = pages.getOrNull(shownIndex)
                Box(
                    modifier = Modifier
                        .size(width = previewWidth, height = previewHeight)
                        .clip(AppShapes.card)
                        .background(Color.Black.copy(alpha = 0.82f))
                        .border(1.dp, Color.White.copy(alpha = 0.28f), AppShapes.card),
                ) {
                    PixivImage(
                        url = previewPage?.displayUrl ?: previewPage?.originalUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Text(
                        text = "${shownIndex + 1} / $pageCount",
                        style = labelStyle,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.62f))
                            .padding(vertical = 2.dp),
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(AppShapes.pill)
                .background(ImageScrim)
                .border(0.5.dp, Color.White.copy(alpha = 0.16f), AppShapes.pill)
                .padding(horizontal = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = "${shownIndex + 1}",
                style = labelStyle,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val paddingPx = 8.dp.toPx()
                            val usable = (size.width - paddingPx * 2f).coerceAtLeast(1f)
                            val fraction = ((offset.x - paddingPx) / usable).coerceIn(0f, 1f)
                            val target = scrubberPageIndex(fraction, pageCountState)
                            onJumpState(target)
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                val paddingPx = 8.dp.toPx()
                                val usable = (size.width - paddingPx * 2f).coerceAtLeast(1f)
                                val fraction = ((offset.x - paddingPx) / usable).coerceIn(0f, 1f)
                                draggingFraction = fraction
                                val target = scrubberPageIndex(fraction, pageCountState)
                                if (target != currentIdxState) onJumpState(target)
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val paddingPx = 8.dp.toPx()
                                val usable = (size.width - paddingPx * 2f).coerceAtLeast(1f)
                                val fraction = ((change.position.x - paddingPx) / usable).coerceIn(0f, 1f)
                                draggingFraction = fraction
                                val target = scrubberPageIndex(fraction, pageCountState)
                                if (target != currentIdxState) onJumpState(target)
                            },
                            onDragEnd = {
                                val target = draggingFraction?.let { scrubberPageIndex(it, pageCountState) }
                                draggingFraction = null
                                if (target != null) onJumpState(target)
                            },
                            onDragCancel = {
                                draggingFraction = null
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                val isDragging = draggingFraction != null
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val trackHeight = 3.5.dp.toPx()
                    val thumbRadius = if (isDragging) 7.dp.toPx() else 5.dp.toPx()
                    val horizontalPad = 8.dp.toPx()
                    val trackLeft = horizontalPad
                    val trackWidth = (size.width - horizontalPad * 2f).coerceAtLeast(1f)
                    val centerY = size.height / 2f
                    val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.25f),
                        topLeft = Offset(trackLeft, centerY - trackHeight / 2f),
                        size = Size(trackWidth, trackHeight),
                        cornerRadius = corner,
                    )
                    val activeWidth = (trackWidth * shownFraction).coerceIn(0f, trackWidth)
                    if (activeWidth > 0f) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.92f),
                            topLeft = Offset(trackLeft, centerY - trackHeight / 2f),
                            size = Size(activeWidth, trackHeight),
                            cornerRadius = corner,
                        )
                    }
                    drawCircle(
                        color = Color.White,
                        radius = thumbRadius,
                        center = Offset(trackLeft + activeWidth, centerY),
                    )
                }
            }
            Text(
                text = "$pageCount",
                style = labelStyle,
                color = Color.White.copy(alpha = 0.72f),
            )
        }
    }
}

@Composable
private fun ViewerActionBar(
    modifier: Modifier = Modifier,
    illustId: Long,
    isBookmarked: Boolean,
    isGif: Boolean,
    isOriginal: Boolean,
    onBookmark: () -> Unit,
    onDownload: () -> Unit,
    onWallpaper: () -> Unit,
    onOriginal: () -> Unit,
) {
    val favoriteScale = rememberFavoriteBounceScale(illustId, isBookmarked)
    HorizontalFloatingToolbar(
        expanded = true,
        // 纯黑背景图上给悬浮胶囊补极淡白描边，避免边界融进背景
        modifier = modifier.border(0.5.dp, Color.White.copy(alpha = 0.14f), AppShapes.pill),
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors().copy(
            // 黑底浏览场景：统一 ImageScrim（70% 黑）+ 白色/遮罩红内容
            toolbarContainerColor = ImageScrim,
            toolbarContentColor = Color.White,
        ),
    ) {
        IconButton(onClick = onBookmark) {
            Icon(
                imageVector = if (isBookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = stringResource(if (isBookmarked) R.string.viewer_cd_unbookmark else R.string.viewer_cd_bookmark),
                tint = if (isBookmarked) MaterialTheme.extendedColors.favoriteOnScrim else Color.White,
                modifier = Modifier.graphicsLayer {
                    scaleX = favoriteScale
                    scaleY = favoriteScale
                },
            )
        }
        IconButton(onClick = onDownload) {
            Icon(
                imageVector = Icons.Filled.Download,
                contentDescription = stringResource(R.string.viewer_cd_download_original),
            )
        }
        IconButton(onClick = onWallpaper, enabled = !isGif) {
            Icon(
                imageVector = Icons.Filled.Wallpaper,
                contentDescription = stringResource(R.string.viewer_cd_set_wallpaper),
            )
        }
        FilledIconToggleButton(
            checked = isOriginal,
            onCheckedChange = { onOriginal() },
            enabled = !isGif,
        ) {
            Icon(
                imageVector = Icons.Filled.HighQuality,
                contentDescription = stringResource(R.string.viewer_cd_view_original),
            )
        }
    }
}
