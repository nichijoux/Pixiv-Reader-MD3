package com.pixiv.reader.feature.reader.ui

import android.util.Log
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.config.AppLanguage
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.VolumeKeyPaging
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.SystemBarsEffect
import com.pixiv.reader.feature.reader.R
import com.pixiv.reader.feature.reader.state.ReaderLoadState
import com.pixiv.reader.feature.reader.state.ReaderPanel
import com.pixiv.reader.feature.reader.state.ReaderViewModel
import com.pixiv.reader.feature.reader.state.rememberReaderFontFamily
import com.pixiv.reader.feature.reader.state.toggle
import java.io.File

private class ReaderBrightness(val original: Float) {
    val levels = linkedMapOf<Any, Float>()
}

// 切章过渡期间两个阅读器共享窗口，最后退出时才恢复原始亮度。
private val readerBrightness = java.util.WeakHashMap<android.view.Window, ReaderBrightness>()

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
    val paper = remember(viewModel) { ReaderPaperState() }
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
                            paper.nextPage()
                            true
                        } else false
                    }
                    !confirmClearFont && activePanel != ReaderPanel.SEARCH &&
                        (event.key == Key.DirectionLeft || event.key == Key.PageUp) -> {
                        if (prefs.pageMode != ReaderPageMode.SCROLL) {
                            paper.previousPage()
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
        VolumeKeyPaging(
            enabled = prefs.volumeKeyPaging && prefs.pageMode != ReaderPageMode.SCROLL &&
                (activePanel == null || layout.tocDocked) && !confirmClearFont && !confirmingTranslation,
        ) { forward -> if (forward) paper.nextPage() else paper.previousPage() }

        ReaderDocument(
            state = when (val current = loadState) {
                ReaderLoadState.Loading -> LoadState.Loading
                ReaderLoadState.Empty -> LoadState.Content(null)
                is ReaderLoadState.Error -> LoadState.Error(
                    stringResource(current.message.res, *current.message.args.toTypedArray()),
                )
                is ReaderLoadState.Ready -> LoadState.Content(current.document)
            },
            themeColors = themeColors,
            onRetry = viewModel::load,
            modifier = gestures.modifier.tapZones(prefs.pageMode, paper, controlsVisible, toggleBars) {
                setBarsVisible(false)
            },
        ) { original ->
            ReaderChapterPaper(
                state = paper,
                document = displayDocument ?: original,
                layout = layout,
                prefs = prefs,
                themeColors = themeColors,
                fontFamily = rememberReaderFontFamily(prefs.fontFamily, customFont),
                restoreOffset = viewModel.restoreOffset,
                jumpToChar = jumpToChar ?: searchJump,
                onJumpHandled = onJumpHandled,
                onPosition = viewModel::reportPosition,
                onOpenImage = onOpenImage,
                barsVisible = controlsVisible,
                onCloseBars = { setBarsVisible(false) },
                onToggleBars = toggleBars,
                onPrevChapterRequest = onPrevChapterRequest,
                onNextChapterRequest = onNextChapterRequest,
                onFailure = { Log.w("ReaderPaginator", "排版失败", it) },
            )
        }

        // 顶栏浮层：返回 / 标题 / 更多（浮在正文之上，不挤压正文布局）
        // 沉浸式：Box 实色背景覆盖状态栏（时间栏）区域，内部内容再避让状态栏
        // 进出场动画：从顶部滑入 / 滑出 + 淡入淡出
        val topBarVisible = controlsVisible || loadState is ReaderLoadState.Error || loadState is ReaderLoadState.Empty
        ReaderBar(visible = topBarVisible, top = true) {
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

        ReaderStatusBar(novel?.title.orEmpty(), paper.pageInfo, themeColors)

        ReaderTranslationLayer(
            translation, themeColors, prefs.fontSize,
            visible = readyState != null && activePanel == null,
            controlsVisible = controlsVisible,
            onMove = { if (it < 0) viewModel.previousTranslation() else viewModel.nextTranslation() },
            onRetry = viewModel::retryTranslation,
            onClose = viewModel::stopTranslation,
        )

        ReaderBar(visible = controlsVisible, top = false) {
            ReaderBottomToolBar(
                themeColors = themeColors,
                paper = paper,
                pageMode = prefs.pageMode,
                percentage = percentage,
                documentLength = document?.textLength,
                activePanel = activePanel.takeUnless { layout.tocDocked },
                onTogglePanel = togglePanel,
                onJump = { jumpToChar = it },
                canPrevChapter = tocIndex > 0,
                canNextChapter = (inDocument || tocIndex >= 0) && tocIndex < toc.lastIndex,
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
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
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
