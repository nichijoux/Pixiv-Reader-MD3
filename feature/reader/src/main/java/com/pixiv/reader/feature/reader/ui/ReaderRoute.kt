package com.pixiv.reader.feature.reader.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.LocalActivity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.pixiv.reader.core.common.config.AppLanguage
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.LocalVolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.GestureHintCard
import com.pixiv.reader.core.ui.component.feedback.GestureHintItem
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.reader.R
import com.pixiv.reader.feature.reader.state.ReaderFontSizeRange
import com.pixiv.reader.feature.reader.state.ReaderLoadState
import com.pixiv.reader.feature.reader.state.ReaderPanel
import com.pixiv.reader.feature.reader.state.ReaderTapZone
import com.pixiv.reader.feature.reader.state.ReaderViewModel
import com.pixiv.reader.feature.reader.state.ReaderSpread
import com.pixiv.reader.feature.reader.state.rememberReaderFontFamily
import com.pixiv.reader.feature.reader.state.rememberReaderTextStyle
import com.pixiv.reader.feature.reader.state.readerTapZone
import com.pixiv.reader.feature.reader.state.indexForChar
import com.pixiv.reader.feature.reader.state.toggle
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 快速轻点检测：无移动且在长按阈值内抬起才回调。
 * 不消费 down/move 且 requireUnconsumed=false：下层 Pager/LazyColumn/卷页消费的移动仍可见，
 * 翻页/滚动手势的松手 up 才不会被误判为轻点（「滑动误触工具栏」的根因）。
 */
private fun Modifier.quickTap(onTap: (Offset, Size) -> Unit): Modifier = composed {
    val currentTap by rememberUpdatedState(onTap)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var tapPosition = Offset.Zero
            var tapped = false
            while (true) {
                // awaitPointerEvent 默认 Main pass：下层 Pager/LazyColumn/卷页 消费的移动事件仍可见，
                // 翻页/滚动手势的松手 up 不会因消费被跳过 → 配合下方移动判定取消误判点击
                val event = awaitPointerEvent()
                if (event.changes.size > 1) break
                val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                if (change.changedToUpIgnoreConsumed()) {
                    // 抬起：按住时长 < 长按阈值 且 无移动 → 快速点击
                    if (change.uptimeMillis - down.uptimeMillis <
                        viewConfiguration.longPressTimeoutMillis
                    ) {
                        tapPosition = down.position
                        tapped = true
                    }
                    break
                }
                // 移动超 slop = 拖动（含长按后拖动）→ 取消点击，事件留给下层滚动
                if (change.positionChanged() &&
                    (change.position - down.position).getDistance() >
                    viewConfiguration.touchSlop
                ) {
                    break
                }
            }
            if (tapped) {
                currentTap(tapPosition, Size(size.width.toFloat(), size.height.toFloat()))
            }
        }
    }
}

/**
 * 触控井字九宫格（quickTap 之上，分区判定与仿真模式共用 [readerTapZone]）：中间格切换工具栏；
 * 其余 8 格同样沿中间对称轴平分为左右两半——工具栏显示时点击关闭（避免误翻页），隐藏时
 * 左半区翻上一页、右半区翻下一页（滑动模式无翻页，仅关闭工具栏）。
 */
private fun Modifier.tapZones(
    isBarsVisible: () -> Boolean,
    onToggleBars: () -> Unit,
    onCloseBars: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
): Modifier = quickTap { offset, containerSize ->
    // 中间格切换工具栏；左右半区翻页/关闭
    when (readerTapZone(offset.x, offset.y, containerSize.width, containerSize.height)) {
        ReaderTapZone.CENTER -> onToggleBars()
        ReaderTapZone.LEFT -> if (isBarsVisible()) onCloseBars() else onPrevPage()
        ReaderTapZone.RIGHT -> if (isBarsVisible()) onCloseBars() else onNextPage()
    }
}

private class ReaderBrightness(val original: Float) {
    val levels = linkedMapOf<Any, Float>()
}

// 切章过渡期间两个阅读器共享窗口，最后退出时才恢复原始亮度。
private val readerBrightness = java.util.WeakHashMap<android.view.Window, ReaderBrightness>()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderRoute(
    novelId: Long? = null,
    onBack: () -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenImage: (String) -> Unit = {},
    toEnd: Boolean = false,
    onOpenNovelToEnd: (Long) -> Unit = onOpenNovel,
    viewModel: ReaderViewModel = hiltViewModel(),
) {
    val loadState by viewModel.loadState.collectAsStateWithLifecycle()
    val readyState = loadState as? ReaderLoadState.Ready
    val novel = readyState?.novel
    val document = readyState?.document
    val isOffline = viewModel.isOffline
    val translation by viewModel.translation.collectAsStateWithLifecycle()
    var translationConsent by remember(viewModel) { mutableStateOf<Long?>(null) }
    val confirmingTranslation = translationConsent == translation.revision && readyState != null
    val displayDocument by viewModel.displayDocument.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val gestureHintComplete by viewModel.gestureHintComplete.collectAsStateWithLifecycle()

    // 简繁转换区仅应用语言为中文（简体/繁体）时显示
    val systemLanguage = LocalConfiguration.current.locales[0].language
    val showChineseConvert = when (prefs.appLanguage) {
        AppLanguage.ZH, AppLanguage.ZH_TW -> true
        AppLanguage.EN, AppLanguage.JA -> false
        else -> systemLanguage.startsWith("zh")
    }

    LaunchedEffect(viewModel, toEnd) {
        if (toEnd) viewModel.seekToEnd()
        viewModel.load()
    }

    val percentage by viewModel.percentage.collectAsStateWithLifecycle()
    // 开关状态机：单流收集
    val markState by viewModel.markState.collectAsStateWithLifecycle()
    val markerLookup by viewModel.markerLookup.collectAsStateWithLifecycle()
    val bookmarkState by viewModel.bookmarkState.collectAsStateWithLifecycle()
    val watchlistState by viewModel.watchlistState.collectAsStateWithLifecycle()

    val toc by viewModel.toc.collectAsStateWithLifecycle()
    val tocLoading by viewModel.tocLoading.collectAsStateWithLifecycle()
    val search by viewModel.searchSession.state.collectAsStateWithLifecycle()

    // 目录内当前章节位置：驱动翻页跨章与底栏上/下一章圆钮可用性（非系列只有当前一条 → 双向禁用）
    val tocIndex = toc.indexOfFirst { it.novelId == novelId }
    val onPrevChapterRequest: () -> Unit = {
        if (tocIndex > 0) toc.getOrNull(tocIndex - 1)?.novelId?.let(onOpenNovelToEnd)
    }
    val onNextChapterRequest: () -> Unit = {
        if (tocIndex >= 0) toc.getOrNull(tocIndex + 1)?.novelId?.let(onOpenNovel)
    }

    val isDark = isSystemInDarkTheme()
    val effectiveTheme = if (prefs.followSystem) {
        if (isDark) ReaderThemeMode.NIGHT else ReaderThemeMode.PAPER
    } else {
        prefs.readerTheme
    }
    val themeColors = remember(effectiveTheme) { readerThemeColors(effectiveTheme) }
    val notificationHostState = rememberNotificationHostState()
    var confirmClearFont by remember { mutableStateOf(false) }
    var pageInfo by remember { mutableStateOf(0 to 0) }
    var barsVisible by remember { mutableStateOf(false) }
    var activePanel by remember(novelId) { mutableStateOf<ReaderPanel?>(null) }
    var jumpToChar by remember(viewModel) { mutableStateOf<Int?>(null) }
    val matchOffset = search.matches.getOrNull(search.index)
    var searchJump by remember(viewModel, activePanel, search.query, matchOffset) {
        mutableStateOf(matchOffset.takeIf { activePanel == ReaderPanel.SEARCH })
    }
    val onJumpHandled = {
        jumpToChar = null
        searchJump = null
    }

    val readerFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val closePanel: () -> Unit = {
        if (activePanel == ReaderPanel.SEARCH) keyboard?.hide()
        if (activePanel == ReaderPanel.SEARCH || activePanel == ReaderPanel.TOC) readerFocus.requestFocus()
        activePanel = null
    }
    val setBarsVisible: (Boolean) -> Unit = { visible ->
        if (!visible) closePanel()
        barsVisible = visible
    }
    val togglePanel: (ReaderPanel) -> Unit = { requested ->
        if (translation.enabled) viewModel.stopTranslation()
        val next = activePanel.toggle(requested)
        if (activePanel == ReaderPanel.SEARCH) closePanel()
        activePanel = next
    }
    LaunchedEffect(readerFocus) { readerFocus.requestFocus() }
    BackHandler(enabled = activePanel != null) { closePanel() }
    BackHandler(enabled = translation.enabled && activePanel == null) { viewModel.stopTranslation() }

    // 底栏只使用完整章节的页码，避免把首屏预览的边缘误当成章节边界。
    var chapterSpreads by remember { mutableStateOf<List<ReaderSpread>>(emptyList()) }
    val customFont = remember(prefs.customFontPath) {
        prefs.customFontPath.takeIf { it.isNotBlank() }?.let {
            runCatching { FontFamily(Font(File(it))) }.getOrNull()
        }
    }
    val fontPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importCustomFont) }

    UiMessageEffect(viewModel.message, notificationHostState)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(viewModel, lifecycle) {
        // 后台被回收不一定执行 onDispose；先提交仍在防抖窗口内的本地阅读位置。
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                translationConsent = null
                viewModel.stopTranslation()
                if (isOffline) viewModel.flushProgress()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            viewModel.stopTranslation()
            viewModel.flushProgress()
        }
    }

    // 亮度联动系统（真实屏幕亮度，非遮罩）：
    // screenBrightness 为窗口属性——手动 0.05~0.99 映射 5%~100%，1.0 保留为系统自动亮度；
    // 同时按阅读器四套独立色板同步系统状态栏与导航栏图标极性，防止浅色系统+夜间阅读状态栏隐形。
    val window = LocalActivity.current?.window
    val view = LocalView.current
    val isLightReaderTheme = effectiveTheme == ReaderThemeMode.DAY || effectiveTheme == ReaderThemeMode.PAPER
    val owner = remember { Any() }
    if (window != null) {
        fun applyBrightness(value: Float) {
            if (window.attributes.screenBrightness != value) {
                window.attributes = window.attributes.apply { screenBrightness = value }
            }
        }
        DisposableEffect(window) {
            val controller = WindowCompat.getInsetsController(window, view)
            val prevLightStatus = controller.isAppearanceLightStatusBars
            val prevLightNav = controller.isAppearanceLightNavigationBars
            val state = readerBrightness.getOrPut(window) { ReaderBrightness(window.attributes.screenBrightness) }
            state.levels[owner] = state.original
            onDispose {
                controller.isAppearanceLightStatusBars = prevLightStatus
                controller.isAppearanceLightNavigationBars = prevLightNav
                state.levels.remove(owner)
                applyBrightness(state.levels.values.lastOrNull() ?: state.original)
                if (state.levels.isEmpty()) readerBrightness.remove(window)
            }
        }
        SideEffect {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = isLightReaderTheme
            controller.isAppearanceLightNavigationBars = isLightReaderTheme
            val state = readerBrightness.getValue(window)
            state.levels[owner] = if (prefs.brightness >= 1f) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                else prefs.brightness.coerceIn(0.05f, 1f)
            applyBrightness(state.levels.values.last())
        }
    }
    val haptic = rememberHapticCue()

    val readerScope = rememberCoroutineScope()
    val volumeKeyDispatcher = LocalVolumeKeyDispatcher.current
    // 翻页模式：把 pagerState 提到外层，供左右边缘点击、键盘与音量键共用
    val pagerStateRef =
        remember { mutableStateOf<androidx.compose.foundation.pager.PagerState?>(null) }
    val simTurnRef = remember { mutableStateOf<Pair<() -> Unit, () -> Unit>?>(null) }

    val turnPrevPage: () -> Unit = {
        if (prefs.pageMode == ReaderPageMode.SIMULATION) {
            simTurnRef.value?.first?.invoke()
        } else {
            val ps = pagerStateRef.value
            if (ps != null && ps.currentPage > 0) {
                readerScope.launch { ps.animateScrollToPage(ps.currentPage - 1, animationSpec = tween(220)) }
            } else if (ps != null && chapterSpreads.isNotEmpty()) {
                onPrevChapterRequest()
            }
        }
    }
    val turnNextPage: () -> Unit = {
        if (prefs.pageMode == ReaderPageMode.SIMULATION) {
            simTurnRef.value?.second?.invoke()
        } else {
            val ps = pagerStateRef.value
            if (ps != null && ps.currentPage < ps.pageCount - 1) {
                readerScope.launch { ps.animateScrollToPage(ps.currentPage + 1, animationSpec = tween(220)) }
            } else if (ps != null && chapterSpreads.isNotEmpty()) {
                onNextChapterRequest()
            }
        }
    }

    val currentTurnPrev by rememberUpdatedState(turnPrevPage)
    val currentTurnNext by rememberUpdatedState(turnNextPage)

    var gestureHud by remember { mutableStateOf<Pair<ImageVector, String>?>(null) }
    var gestureHudActive by remember { mutableStateOf(false) }
    LaunchedEffect(gestureHud, gestureHudActive) {
        if (gestureHud != null && !gestureHudActive) {
            delay(800)
            gestureHud = null
        }
    }
    val currentBrightness by rememberUpdatedState(prefs.brightness)
    val currentFontSize by rememberUpdatedState(prefs.fontSize)
    val currentPageMode by rememberUpdatedState(prefs.pageMode)

    val tocPanel: @Composable (Boolean, Boolean) -> Unit = { enabled, docked ->
        ReaderTocPanel(
            toc = toc,
            tocLoading = tocLoading,
            currentNovelId = novelId,
            themeColors = themeColors,
            enabled = enabled,
            docked = docked,
            onJumpToChar = { jumpToChar = it },
            onOpenNovel = onOpenNovel,
            onClose = closePanel,
        )
    }

    ReaderWorkspace(
        prefs = prefs,
        tocOpen = activePanel == ReaderPanel.TOC && toc.size > 1,
        toc = { tocPanel(true, true) },
        modifier = Modifier
            .fillMaxSize()
            .background(themeColors.background)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || confirmingTranslation) return@onPreviewKeyEvent false
                when {
                    !confirmClearFont && (event.isCtrlPressed || event.isMetaPressed) && event.key == Key.F -> {
                        if (translation.enabled) viewModel.stopTranslation()
                        barsVisible = true
                        activePanel = ReaderPanel.SEARCH
                        true
                    }
                    event.key == Key.Escape -> {
                        when {
                            confirmClearFont -> confirmClearFont = false
                            activePanel != null -> closePanel()
                            translation.enabled -> viewModel.stopTranslation()
                            barsVisible -> setBarsVisible(false)
                            else -> onBack()
                        }
                        true
                    }
                    !confirmClearFont && activePanel != ReaderPanel.SEARCH &&
                        (event.key == Key.DirectionRight || event.key == Key.PageDown || event.key == Key.Spacebar) -> {
                        if (prefs.pageMode != ReaderPageMode.SCROLL) {
                            turnNextPage()
                            true
                        } else false
                    }
                    !confirmClearFont && activePanel != ReaderPanel.SEARCH &&
                        (event.key == Key.DirectionLeft || event.key == Key.PageUp) -> {
                        if (prefs.pageMode != ReaderPageMode.SCROLL) {
                            turnPrevPage()
                            true
                        } else false
                    }
                    else -> false
                }
            }
            .focusRequester(readerFocus)
            .focusable(),
    ) { layout ->
        // 目录停靠时不让浮层遮住正文，正文保留翻页/缩放，轻点中央或返回可收起目录。
        val controlsVisible = barsVisible && !layout.tocDocked
        val currentBarsVisible by rememberUpdatedState(controlsVisible)
        val toggleBars: () -> Unit = {
            if (layout.tocDocked) closePanel() else setBarsVisible(!barsVisible)
        }
        DisposableEffect(
            volumeKeyDispatcher, prefs.volumeKeyPaging, prefs.pageMode,
            activePanel, layout.tocDocked, confirmClearFont, confirmingTranslation,
        ) {
            val enabled = volumeKeyDispatcher != null &&
                prefs.volumeKeyPaging &&
                prefs.pageMode != ReaderPageMode.SCROLL &&
                (activePanel == null || layout.tocDocked) &&
                !confirmClearFont && !confirmingTranslation
            if (!enabled) {
                onDispose {}
            } else {
                val unregister = volumeKeyDispatcher.register { keyCode ->
                    when (keyCode) {
                        AndroidKeyEvent.KEYCODE_VOLUME_DOWN -> { currentTurnNext(); true }
                        AndroidKeyEvent.KEYCODE_VOLUME_UP -> { currentTurnPrev(); true }
                        else -> false
                    }
                }
                onDispose { unregister() }
            }
        }

        // 正文占满阅读区（工具栏为浮层，不挤压正文）。
        // 沉浸式：顶部不做 statusBarsPadding——纸面（含翻页/仿真几何）从屏幕最顶开始
        // 覆盖状态栏区域，文字避让由 pageHeight 与各内容组件的 contentTopInset 承担；
        // 底部不做 navigationBarsPadding：纸面延伸到系统导航栏，文字避让由 pageHeight 承担。
        Box(
            modifier = Modifier
                .fillMaxSize()
                // 左边缘纵滑调亮度（仅翻页/仿真模式防与滚动冲突）+ 双指捏合调字号（全模式可用）
                .pointerInput(Unit) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val startInLeftEdge = down.position.x < size.width * 0.16f
                        var totalDx = 0f
                        var totalDy = 0f
                        var mode = 0 // 0=未定 1=亮度 2=捏合字号
                        var dragBrightness = currentBrightness
                        var pinchStartSize = currentFontSize
                        var pinchScale = 1f
                        var lastAppliedSize = currentFontSize
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (currentBarsVisible) break

                                if (pressed.size >= 2) {
                                    val zoom = event.calculateZoom()
                                    if (zoom != 1f) {
                                        pinchScale *= zoom
                                        if (mode == 0 && abs(pinchScale - 1f) > 0.04f) {
                                            mode = 2
                                            pinchStartSize = currentFontSize
                                            lastAppliedSize = pinchStartSize
                                            gestureHudActive = true
                                        }
                                        if (mode == 2) {
                                            event.changes.forEach { it.consume() }
                                            val next = (pinchStartSize * pinchScale)
                                                .roundToInt()
                                                .toFloat()
                                                .coerceIn(ReaderFontSizeRange.start, ReaderFontSizeRange.endInclusive)
                                            if (next != lastAppliedSize) {
                                                lastAppliedSize = next
                                                haptic(PixivHaptics.HapticCue.SELECT)
                                                viewModel.onFontSizeChange(next, persist = false)
                                            }
                                            gestureHud = Icons.Filled.FormatSize to "${next.roundToInt()} sp"
                                        }
                                    }
                                    continue
                                }

                                if (mode == 2) break
                                if (!startInLeftEdge || currentPageMode == ReaderPageMode.SCROLL) continue
                                val change = pressed.firstOrNull { it.id == down.id } ?: continue
                                val delta = change.positionChange()
                                totalDx += delta.x
                                totalDy += delta.y
                                if (mode == 0) {
                                    if (abs(totalDx) > touchSlop && abs(totalDx) >= abs(totalDy)) break
                                    if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx) * 1.4f) {
                                        mode = 1
                                        // 自动亮度起滑时从 70% 接手，避免刚一上滑跳到 100% 触发自动亮度哨兵
                                        dragBrightness = if (currentBrightness >= 1f) 0.7f else currentBrightness.coerceIn(ReaderManualBrightnessRange)
                                        gestureHudActive = true
                                    }
                                }
                                if (mode == 1) {
                                    change.consume()
                                    val step = -delta.y / (size.height * 0.65f).coerceAtLeast(1f)
                                    dragBrightness = (dragBrightness + step).coerceIn(ReaderManualBrightnessRange)
                                    viewModel.onBrightnessChange(dragBrightness, persist = false)
                                    val pct = ((dragBrightness / READER_BRIGHTNESS_MAX_MANUAL) * 100f).roundToInt().coerceIn(5, 100)
                                    gestureHud = Icons.Filled.Brightness6 to "$pct%"
                                }
                            }
                        } finally {
                            if (mode == 1) viewModel.onBrightnessChange(dragBrightness, persist = true)
                            else if (mode == 2) viewModel.onFontSizeChange(lastAppliedSize, persist = true)
                            if (mode != 0) gestureHudActive = false
                        }
                    }
                }
                // 触控井字九宫格：宽高各三等分，仅中间格点击切换工具栏（唤出/关闭）；
                // 其余 8 格沿中间对称轴平分左右两半——工具栏显示时点击关闭（避免误翻页），
                // 隐藏时左半区翻上一页、右半区翻下一页（滑动模式无翻页，左右半区仅关闭工具栏）；
                // 仿真模式：点击由内部处理（同一九宫格分区）。
                .then(
                    when (prefs.pageMode) {
                        ReaderPageMode.PAGINATE -> Modifier.tapZones(
                            isBarsVisible = { controlsVisible },
                            onToggleBars = toggleBars,
                            onCloseBars = { setBarsVisible(false) },
                            onPrevPage = turnPrevPage,
                            onNextPage = turnNextPage,
                        )

                        ReaderPageMode.SCROLL -> Modifier.tapZones(
                            isBarsVisible = { controlsVisible },
                            onToggleBars = toggleBars,
                            onCloseBars = { setBarsVisible(false) },
                            // 滑动模式无翻页：左右半区仅工具栏显示时关闭，隐藏时无操作
                            onPrevPage = {},
                            onNextPage = {},
                        )

                        ReaderPageMode.SIMULATION -> Modifier // 仿真模式点击由内部处理
                    }
                ),
        ) {
            // Crossfade：加载完成（Loading/Error/空态 → 正文）淡入过渡，
            // 状态页统一包在 ReaderScopedTheme 内，确保不泄露应用主题色。
            val motionScheme = MaterialTheme.motionScheme
            Crossfade(targetState = loadState, animationSpec = motionScheme.fastEffectsSpec(), label = "readerLoadState") { state ->
                when (state) {
                    ReaderLoadState.Loading -> ReaderScopedTheme(themeColors) { LoadingBox() }
                    is ReaderLoadState.Error -> ReaderScopedTheme(themeColors) {
                        ErrorBox(
                            message = stringResource(state.message.res, *state.message.args.toTypedArray()),
                            onRetry = viewModel::load,
                        )
                    }
                    ReaderLoadState.Empty -> ReaderScopedTheme(themeColors) {
                        EmptyBox(stringResource(R.string.reader_empty_content))
                    }
                    is ReaderLoadState.Ready -> {
                        val doc = displayDocument ?: state.document
                        // 单双页共用一个组合位置。调整窗口或开关目录不会丢失字符锚点。
                        AdaptiveContentBox(maxWidth = layout.maxPaperWidth) {
                            BoxWithConstraints {
                                val contentWidth = LocalDensity.current.readerTextWidth(
                                    constraints.maxWidth,
                                    layout.columns,
                                )
                                // 沉浸式：纸面从屏幕顶（覆盖状态栏）延伸到导航栏上沿，
                                // 文字排版避开状态栏与导航栏（由 pageHeight 与内容顶部 inset 承担）
                                val statusBarTop = WindowInsets.statusBars
                                    .asPaddingValues()
                                    .calculateTopPadding()
                                val navBarBottom = WindowInsets.navigationBars
                                    .asPaddingValues()
                                    .calculateBottomPadding()
                                val pageHeight = (maxHeight - PAGE_V_PADDING * 2 - statusBarTop -
                                    navBarBottom - READER_STATUS_BAR_HEIGHT).coerceAtLeast(1.dp)
                                val fontFamilyInstance =
                                    rememberReaderFontFamily(prefs.fontFamily, customFont)
                                val baseStyle = rememberReaderTextStyle(
                                    prefs.fontSize,
                                    prefs.lineHeight,
                                    fontFamilyInstance,
                                    prefs.fontWeight,
                                    prefs.paragraphIndent,
                                    prefs.letterSpacing,
                                )
                                val restoreOffset = viewModel.restoreOffset
                                val scrolling = prefs.pageMode == ReaderPageMode.SCROLL
                                val chapter = rememberChapterLayout(
                                    doc, restoreOffset, baseStyle, prefs.paragraphSpacing,
                                    contentWidth, pageHeight, layout.columns, scrolling,
                                )
                                if (chapter == null) {
                                    LoadingBox()
                                    return@BoxWithConstraints
                                }
                                // 首屏窗口不是完整章节，页数、跨章操作和外部跳转必须等全章就绪。
                                val spreads = chapter.spreads
                                val pendingJump = (jumpToChar ?: searchJump).takeIf { chapter.complete }
                                val reportPage: (Int, Int) -> Unit = { c, t ->
                                    pageInfo = if (chapter.complete) c to t else 0 to 0
                                }
                                DisposableEffect(chapter, prefs.pageMode) {
                                    chapterSpreads = if (chapter.complete) spreads else emptyList()
                                    onDispose {
                                        chapterSpreads = emptyList()
                                        simTurnRef.value = null
                                    }
                                }
                                CompositionLocalProvider(LocalContentColor provides themeColors.text) {
                                    if (scrolling) {
                                        ScrollReaderContent(
                                            items = chapter.items,
                                            complete = chapter.complete,
                                            viewportHeight = constraints.maxHeight,
                                            restoreCharOffset = restoreOffset,
                                            jumpToChar = pendingJump,
                                            onPosition = viewModel::reportPosition,
                                            onPageInfo = reportPage,
                                            onOpenImage = onOpenImage,
                                            onJumpHandled = onJumpHandled,
                                            modifier = Modifier
                                                // 滚动模式非纸面页：内容整体避让状态栏（翻页/仿真才沉浸覆盖）
                                                .statusBarsPadding()
                                                .navigationBarsPadding()
                                                .padding(bottom = READER_STATUS_BAR_HEIGHT),
                                        )
                                    } else {
                                        val onSpreadPageChange: (Int, Int) -> Unit = { index, offset ->
                                            viewModel.reportPosition(offset, chapter.complete && index == spreads.lastIndex, scrolling = false)
                                        }
                                        if (prefs.pageMode == ReaderPageMode.SIMULATION) {
                                            SimulationPageContent(
                                                spreads = spreads,
                                                columns = layout.columns,
                                                pageHeight = pageHeight,
                                                contentTopInset = statusBarTop,
                                                backgroundColor = themeColors.background,
                                                restoreCharOffset = restoreOffset,
                                                jumpToChar = pendingJump,
                                                onPageChange = onSpreadPageChange,
                                                onPageInfo = reportPage,
                                                onOpenImage = onOpenImage,
                                                barsVisible = controlsVisible,
                                                onCloseBars = { setBarsVisible(false) },
                                                onToggleBars = toggleBars,
                                                onPrevChapterRequest = { if (chapter.complete) onPrevChapterRequest() },
                                                onNextChapterRequest = { if (chapter.complete) onNextChapterRequest() },
                                                onJumpHandled = onJumpHandled,
                                                onBindTurnActions = { prev, next -> simTurnRef.value = prev to next },
                                            )
                                        } else {
                                            val pagerState = rememberPagerState(
                                                initialPage = spreads.indexForChar(restoreOffset),
                                                pageCount = { spreads.size },
                                            )
                                            DisposableEffect(pagerState) {
                                                pagerStateRef.value = pagerState
                                                onDispose { pagerStateRef.value = null }
                                            }
                                            PagerReaderContent(
                                                pagerState = pagerState,
                                                spreads = spreads,
                                                pageHeight = pageHeight,
                                                contentTopInset = statusBarTop,
                                                restoreCharOffset = restoreOffset,
                                                jumpToChar = pendingJump,
                                                onPageChange = onSpreadPageChange,
                                                onPageInfo = reportPage,
                                                onOpenImage = onOpenImage,
                                                onJumpHandled = onJumpHandled,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 顶栏浮层：返回 / 标题 / 更多（浮在正文之上，不挤压正文布局）
        // 沉浸式：Box 实色背景覆盖状态栏（时间栏）区域，内部内容再避让状态栏
        // 进出场动画：从顶部滑入 / 滑出 + 淡入淡出
        val topBarVisible = controlsVisible || loadState is ReaderLoadState.Error || loadState is ReaderLoadState.Empty
        val chromeMotion = MaterialTheme.motionScheme
        AnimatedVisibility(
            visible = topBarVisible,
            enter = slideInVertically(chromeMotion.fastEffectsSpec<IntOffset>()) { -it } + fadeIn(chromeMotion.fastEffectsSpec()),
            exit = slideOutVertically(chromeMotion.fastEffectsSpec<IntOffset>()) { -it } + fadeOut(chromeMotion.fastEffectsSpec()),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ReaderTopBar(
                themeColors = themeColors,
                title = novel?.title ?: stringResource(R.string.reader_title_default),
                isOffline = isOffline,
                isBookmarked = bookmarkState.isOn,
                isMarked = markState.isOn,
                markerLookup = markerLookup,
                isWatchlisted = watchlistState.isOn,
                canWatch = novel?.series?.id?.let { it > 0L } == true,
                onBack = onBack,
                onToggleBookmark = viewModel::toggleBookmark,
                onToggleMark = viewModel::toggleMark,
                onToggleWatchlist = viewModel::toggleWatchlist,
                translating = translation.enabled,
                onTranslation = if (readyState == null) null else {
                    {
                        closePanel()
                        if (translation.enabled) viewModel.stopTranslation()
                        else translationConsent = translation.revision
                    }
                },
            )
        }

        // 底部信息条（常驻，工具栏弹出时被其覆盖）：左侧章节标题 + 右侧 第 x/y 页
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(READER_STATUS_BAR_HEIGHT)
                .padding(horizontal = Spacing.lg),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = novel?.title.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    // 随当前阅读器主题文字色自适应，防止系统浅色时夜间/黑底阅读模式下文字隐形。
                    color = themeColors.text.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (pageInfo.second > 0) {
                    Text(
                        text = "${pageInfo.first + 1} / ${pageInfo.second}",
                        style = MaterialTheme.typography.labelMedium,
                        color = themeColors.text.copy(alpha = 0.6f),
                        modifier = Modifier.padding(start = Spacing.md),
                    )
                }
            }
        }

        val translationBottomPadding by animateDpAsState(
            targetValue = if (controlsVisible) READER_BAR_HEIGHT + Spacing.lg else 0.dp,
            animationSpec = chromeMotion.fastSpatialSpec(),
            label = "readerTranslationPadding",
        )
        AnimatedVisibility(
            visible = translation.enabled && readyState != null && activePanel == null,
            enter = slideInVertically(chromeMotion.fastEffectsSpec<IntOffset>()) { it / 2 } + fadeIn(chromeMotion.fastEffectsSpec()),
            exit = slideOutVertically(chromeMotion.fastEffectsSpec<IntOffset>()) { it / 2 } + fadeOut(chromeMotion.fastEffectsSpec()),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = translationBottomPadding),
        ) {
            ReaderTranslationPanel(
                state = translation,
                colors = themeColors,
                fontSize = prefs.fontSize,
                onPrevious = viewModel::previousTranslation,
                onNext = viewModel::nextTranslation,
                onRetry = viewModel::retryTranslation,
                onClose = viewModel::stopTranslation,
            )
        }

        // 底栏进度胶囊：翻页/仿真按跨页页码显示与跳转，滚动模式按全章百分比跳字符
        val progressFraction = if (prefs.pageMode != ReaderPageMode.SCROLL && pageInfo.second > 0) {
            (pageInfo.first + 0.5f) / pageInfo.second
        } else {
            percentage / 100f
        }
        val onProgressSeek: (Float) -> Unit = { f ->
            if (prefs.pageMode != ReaderPageMode.SCROLL && chapterSpreads.isNotEmpty()) {
                // 翻页/仿真：比例 → 跨页起始字符（复用目录/搜索的 jumpToChar 通道）
                val idx = (f * chapterSpreads.size).toInt().coerceIn(0, chapterSpreads.size - 1)
                jumpToChar = chapterSpreads[idx].startChar
            } else {
                document?.let { d ->
                    jumpToChar = (d.textLength * f).toInt().coerceIn(0, d.textLength)
                }
            }
        }

        val canPrevChapter = tocIndex > 0
        val canNextChapter = tocIndex in 0 until toc.lastIndex
        val progressLabel = if (prefs.pageMode != ReaderPageMode.SCROLL && pageInfo.second > 0) {
            "${pageInfo.first + 1} / ${pageInfo.second}"
        } else {
            "$percentage%"
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = slideInVertically(chromeMotion.fastEffectsSpec<IntOffset>()) { it } + fadeIn(chromeMotion.fastEffectsSpec()),
            exit = slideOutVertically(chromeMotion.fastEffectsSpec<IntOffset>()) { it } + fadeOut(chromeMotion.fastEffectsSpec()),
            modifier = Modifier.align(Alignment.BottomCenter).imePadding(),
        ) {
            ReaderBottomToolBar(
                themeColors = themeColors,
                progressFraction = progressFraction,
                progressLabel = progressLabel,
                activePanel = activePanel.takeUnless { layout.tocDocked },
                onTogglePanel = togglePanel,
                onSeekFinished = onProgressSeek,
                canPrevChapter = canPrevChapter,
                canNextChapter = canNextChapter,
                onPrevChapter = onPrevChapterRequest,
                onNextChapter = onNextChapterRequest,
                tocContent = { enabled -> tocPanel(enabled, false) },
                searchContent = { enabled ->
                    ReaderSearchPanel(
                        query = search.query,
                        onQueryChange = viewModel.searchSession::search,
                        pending = search.pending,
                        matchCount = search.matches.size,
                        searchIndex = search.index,
                        onPrev = { viewModel.searchSession.move(-1) },
                        onNext = { viewModel.searchSession.move(1) },
                        themeColors = themeColors,
                        enabled = enabled,
                    )
                },
                appearanceContent = { enabled ->
                    ReaderSettingsPanel(
                        prefs = prefs,
                        effectiveTheme = effectiveTheme,
                        themeColors = themeColors,
                        showChineseConvert = showChineseConvert,
                        enabled = enabled,
                        onFontSizeChange = viewModel::onFontSizeChange,
                        onLineHeightChange = viewModel::onLineHeightChange,
                        onFontFamilyChange = viewModel::onFontFamilyChange,
                        onFontWeightChange = viewModel::onFontWeightChange,
                        onParagraphIndentChange = viewModel::onParagraphIndentChange,
                        onParagraphSpacingChange = viewModel::onParagraphSpacingChange,
                        onLetterSpacingChange = viewModel::onLetterSpacingChange,
                        onThemeChange = viewModel::onManualReaderThemeChange,
                        onPageModeChange = viewModel::onPageModeChange,
                        onDualPageModeChange = viewModel::onDualPageModeChange,
                        onBrightnessChange = viewModel::onBrightnessChange,
                        onFollowSystemChange = viewModel::onFollowSystemChange,
                        onVolumeKeyPagingChange = viewModel::onVolumeKeyPagingChange,
                        onResetTypography = viewModel::resetTypography,
                        onChineseConvertChange = viewModel::onChineseConvertChange,
                        onImportFont = {
                            fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream"))
                        },
                        onClearFont = { confirmClearFont = true },
                    )
                },
            )
        }

        AnimatedVisibility(
            visible = gestureHud != null,
            enter = fadeIn(chromeMotion.fastEffectsSpec()),
            exit = fadeOut(chromeMotion.fastEffectsSpec()),
            modifier = Modifier.align(Alignment.Center),
        ) {
            gestureHud?.let { (icon, text) ->
                Row(
                    modifier = Modifier
                        .clip(AppShapes.pill)
                        .background(ImageScrim)
                        .padding(horizontal = Spacing.lg, vertical = Spacing.smPlus),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(Sizes.s20))
                    Text(text, style = MaterialTheme.typography.titleSmall, color = Color.White)
                }
            }
        }

        val showGestureHint = !gestureHintComplete && !translation.enabled &&
            readyState != null &&
            displayDocument != null &&
            activePanel == null &&
            !confirmClearFont &&
            !barsVisible
        val gestureHints = remember(prefs.pageMode, prefs.volumeKeyPaging) {
            buildReaderGestureHints(prefs.pageMode, prefs.volumeKeyPaging)
        }.map { kind ->
            GestureHintItem(icon = kind.icon, text = stringResource(kind.textRes))
        }
        GestureHintCard(
            visible = showGestureHint,
            title = stringResource(R.string.reader_hint_title),
            items = gestureHints,
            onDismiss = viewModel::dismissGestureHint,
            containerColor = themeColors.topBar,
            contentColor = themeColors.text,
            secondaryContentColor = themeColors.secondary,
            accentColor = themeColors.text,
            borderColor = themeColors.divider,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = Spacing.xl),
        )

        val notificationBottomPadding by animateDpAsState(
            targetValue = when {
                controlsVisible -> READER_BAR_HEIGHT + Spacing.lg
                showGestureHint -> 160.dp
                else -> Spacing.md
            },
            animationSpec = chromeMotion.fastSpatialSpec(),
            label = "readerNotificationPadding",
        )
        NotificationHost(
            state = notificationHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = notificationBottomPadding),
        )
    }

    if (confirmingTranslation) {
        // 只接受弹窗展示过的配置。切换服务、语言或账号后，旧确认自动失效。
        val revision = translation.revision
        ReaderTranslationConsent(
            state = translation,
            local = isOffline,
            onConfirm = {
                translationConsent = null
                setBarsVisible(false)
                viewModel.startTranslation(revision)
            },
            onDismiss = { translationConsent = null },
        )
    }

    if (confirmClearFont) {
        ConfirmDialog(
            title = stringResource(R.string.reader_settings_clear_font_title),
            message = stringResource(R.string.reader_settings_clear_font_message),
            confirmText = stringResource(R.string.reader_settings_clear),
            onConfirm = {
                viewModel.clearCustomFont()
                confirmClearFont = false
            },
            onDismiss = { confirmClearFont = false },
        )
    }
}
