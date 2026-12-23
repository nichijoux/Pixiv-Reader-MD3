package com.pixiv.reader.feature.reader.ui

import android.util.Log
import android.view.KeyEvent as AndroidKeyEvent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.config.AppLanguage
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.LocalVolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.SystemBarsEffect
import com.pixiv.reader.feature.reader.R
import com.pixiv.reader.feature.reader.state.ReaderLoadState
import com.pixiv.reader.feature.reader.state.ReaderPanel
import com.pixiv.reader.feature.reader.state.ReaderSpread
import com.pixiv.reader.feature.reader.state.ReaderViewModel
import com.pixiv.reader.feature.reader.state.indexForChar
import com.pixiv.reader.feature.reader.state.rememberReaderFontFamily
import com.pixiv.reader.feature.reader.state.rememberReaderTextStyle
import com.pixiv.reader.feature.reader.state.toggle
import java.io.File
import kotlinx.coroutines.launch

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
    onOpenNovelDetail: ((Long) -> Unit)? = null,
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

    val headingIndex by viewModel.headingIndex.collectAsStateWithLifecycle()
    val inDocument = toc.firstOrNull()?.novelId == -1L
    val tocIndex = if (inDocument) headingIndex else remember(toc, novelId) {
        toc.indexOfFirst { it.novelId == novelId }
    }
    // 翻到首尾只跨分册，避免末页有多个小节时意外跳回本页。
    val onPrevChapterRequest: () -> Unit = {
        if (!inDocument && tocIndex > 0) toc.getOrNull(tocIndex - 1)?.novelId?.let(onOpenNovelToEnd)
    }
    val onNextChapterRequest: () -> Unit = {
        if (!inDocument && tocIndex >= 0) toc.getOrNull(tocIndex + 1)?.novelId?.let(onOpenNovel)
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

    SystemBarsEffect(darkIcons = effectiveTheme == ReaderThemeMode.DAY || effectiveTheme == ReaderThemeMode.PAPER)
    // 手动亮度上限为 0.99，1.0 保留给系统自动亮度。
    val window = LocalActivity.current?.window
    val owner = remember { Any() }
    if (window != null) {
        fun applyBrightness(value: Float) {
            if (window.attributes.screenBrightness != value) {
                window.attributes = window.attributes.apply { screenBrightness = value }
            }
        }
        DisposableEffect(window) {
            val state = readerBrightness.getOrPut(window) { ReaderBrightness(window.attributes.screenBrightness) }
            state.levels[owner] = state.original
            onDispose {
                state.levels.remove(owner)
                applyBrightness(state.levels.values.lastOrNull() ?: state.original)
                if (state.levels.isEmpty()) readerBrightness.remove(window)
            }
        }
        SideEffect {
            val state = readerBrightness.getValue(window)
            state.levels[owner] = if (prefs.brightness >= 1f) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                else prefs.brightness.coerceIn(0.05f, 1f)
            applyBrightness(state.levels.values.last())
        }
    }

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

    val tocPanel: @Composable (Boolean, Boolean) -> Unit = { enabled, docked ->
        ReaderTocPanel(
            toc = toc,
            tocLoading = tocLoading,
            currentIndex = tocIndex,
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
        val gestures = readerGestureInput(
            prefs, controlsVisible, viewModel::onFontSizeChange, viewModel::onBrightnessChange,
        )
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
                .then(gestures.modifier)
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
                                    onFailure = { Log.w("ReaderPaginator", "排版失败", it) },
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
                onOpenDetail = if (novel != null && novelId != null && novelId > 0L && onOpenNovelDetail != null) {
                    { onOpenNovelDetail(novelId) }
                } else null,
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

        ReaderStatusBar(novel?.title.orEmpty(), pageInfo, themeColors)

        ReaderTranslationLayer(
            translation, themeColors, prefs.fontSize,
            visible = readyState != null && activePanel == null,
            controlsVisible = controlsVisible,
            onMove = { if (it < 0) viewModel.previousTranslation() else viewModel.nextTranslation() },
            onRetry = viewModel::retryTranslation,
            onClose = viewModel::stopTranslation,
        )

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
        val canNextChapter = (inDocument || tocIndex >= 0) && tocIndex < toc.lastIndex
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
                onPrevChapter = {
                    if (inDocument) jumpToChar = toc.getOrNull(tocIndex - 1)?.charOffset
                    else onPrevChapterRequest()
                },
                onNextChapter = {
                    if (inDocument) jumpToChar = toc.getOrNull(tocIndex + 1)?.charOffset
                    else onNextChapterRequest()
                },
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

        ReaderGestureHud(gestures)

        val showGestureHint = !gestureHintComplete && !translation.enabled &&
            readyState != null &&
            displayDocument != null &&
            activePanel == null &&
            !confirmClearFont &&
            !barsVisible
        ReaderGestureHints(showGestureHint, prefs, themeColors, viewModel::dismissGestureHint)

        val notificationBottomPadding by animateDpAsState(
            targetValue = when {
                controlsVisible -> READER_BAR_HEIGHT + Spacing.lg
                showGestureHint -> 160.dp
                else -> Spacing.md
            },
            animationSpec = chromeMotion.fastEffectsSpec(),
            label = "readerNotificationPadding",
        )
        NotificationHost(
            state = notificationHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = notificationBottomPadding.coerceAtLeast(0.dp)),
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
