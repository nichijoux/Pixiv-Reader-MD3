package com.pixiv.reader.feature.reader.ui

import com.pixiv.reader.core.ui.component.detail.ReadingControls
import com.pixiv.reader.core.common.config.Tour
import com.pixiv.reader.shared.design.LocalReaderTours
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.Work
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.config.ReaderEdit
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.LocalVolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.input.VolumeKeyPaging
import com.pixiv.reader.feature.reader.state.*
import com.pixiv.reader.shared.design.BackHandler
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

// Android 在 ViewModel 清理时关闭会话，窗口页面则在离开组合时释放。
@Composable
fun ReaderSession<*>.readingState(toEnd: Boolean, closeOnExit: Boolean): ReaderLoadState {
    LaunchedEffect(this, toEnd) { load(toEnd) }
    DisposableEffect(this) {
        onDispose {
            translation.stop()
            flush()
            if (closeOnExit) close()
        }
    }
    return state.collectAsState().value
}

internal fun ReaderSession<*>.handleBoundaryKey(key: Key, length: Int?, jump: (Int?) -> Unit): Boolean {
    val target = when (key) {
        Key.MoveHome -> 0
        Key.MoveEnd -> length
        else -> return false
    }
    // Home 和首帧布局都可能上报零位置，必须在按键时区分主动跳转。
    userNavigated()
    jump(target)
    return true
}

@Composable
fun ReaderSurface(
    session: ReaderSession<*>,
    loadState: ReaderLoadState,
    pages: PageActions,
    prefs: ReaderPrefsState,
    family: FontFamily,
    systemLanguage: String,
    controls: ReadingControls,
    defaultPrivate: () -> Boolean,
    onOpenImage: (String) -> Unit,
    shown: (Work) -> Work = { it },
    localDetail: Boolean = false,
    requireWatchLookup: Boolean = false,
    onImportFont: () -> Unit,
    onClearFont: () -> Unit,
    onLayoutFailure: (Exception) -> Unit,
    errorText: @Composable (Exception) -> String,
    keyboardWindow: Boolean = false,
    overlay: @Composable BoxScope.(controls: Boolean, hints: Boolean) -> Unit = { _, _ -> },
) {
    val book = (loadState as? ReaderLoadState.Ready)?.book
    val document = book?.document
    val tours = LocalReaderTours.current
    val work = session.onlineWork(book)?.let(shown)
    val watched by session.watched.collectAsState()
    val actions = controls.reading(work, watched, defaultPrivate, session::online, requireWatchLookup)
    val onBack = pages.back
    val openDetail: (() -> Unit)? = if (book != null && session.novelId > 0 && (work != null || localDetail)) {
        { pages.openNovelFromReader(session.novelId, work) }
    } else null
    fun onOpenChapter(item: ReaderTocItem, atEnd: Boolean) {
        if (!session.offline && item.novelId > 0) pages.replaceReader(item.novelId, atEnd, item.title)
    }
    val displayDocument by session.display.collectAsState()
    val translationSession = session.translation
    val translation by translationSession.state.collectAsState()
    val confirmingTranslation = translation.confirming && book != null
    val percentage by session.progress.percentage.collectAsState()
    val markState by session.markState.collectAsState()
    val markerLookup by session.lookup.collectAsState()
    val markerJump by session.markerJump.collectAsState()
    val toc by session.toc.collectAsState()
    val tocLoading by session.tocLoading.collectAsState()
    val tocIndex by session.tocIndex.collectAsState()
    val search by session.search.state.collectAsState()
    val effectiveTheme = prefs.effectiveTheme(isSystemInDarkTheme())
    val themeColors = remember(effectiveTheme) { readerThemeColors(effectiveTheme) }
    var confirmClearFont by remember { mutableStateOf(false) }
    val paper = remember { ReaderPaperState() }
    var barsVisible by remember { mutableStateOf(false) }
    var activePanel by remember { mutableStateOf<ReaderPanel?>(null) }
    var jumpToChar by remember { mutableStateOf<Int?>(null) }

    fun openChapter(direction: Int, edge: Boolean = false) {
        if (edge && keyboardWindow && prefs.pageMode != ReaderPageMode.SIMULATION) return
        val entry = toc.adjacentChapter(tocIndex, direction, edge) ?: return
        session.userNavigated()
        if (entry.novelId == -1L) jumpToChar = entry.charOffset
        else onOpenChapter(entry, direction < 0)
    }

    fun turn(direction: Int): Boolean {
        session.userNavigated()
        if (prefs.pageMode == ReaderPageMode.SCROLL) {
            if (!keyboardWindow || document == null) return false
            jumpToChar = (session.progress.restoreOffset + direction * paper.scrollStep).coerceIn(0, document.textLength)
        } else if (direction < 0) paper.previousPage() else paper.nextPage()
        return true
    }

    val matchOffset = search.offset
    var searchJump by remember(session, activePanel, search.query, matchOffset) {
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
        if (translation.enabled && !keyboardWindow) translationSession.stop()
        val next = activePanel.toggle(requested)
        if (activePanel == ReaderPanel.SEARCH) {
            if (keyboardWindow) session.search.close()
            closePanel()
        }
        activePanel = next
    }
    LaunchedEffect(readerFocus) { readerFocus.requestFocus() }
    BackHandler(enabled = activePanel != null) { closePanel() }
    BackHandler(enabled = translation.enabled && activePanel == null) { translationSession.stop() }

    ReaderWorkspace(
        prefs = prefs,
        modifier = Modifier
            .fillMaxSize()
            .background(themeColors.background)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || confirmingTranslation) return@onPreviewKeyEvent false
                when {
                    !confirmClearFont && (event.isCtrlPressed || event.isMetaPressed) && event.key == Key.F -> {
                        session.userNavigated()
                        if (translation.enabled && !keyboardWindow) translationSession.stop()
                        barsVisible = true
                        activePanel = ReaderPanel.SEARCH
                        true
                    }
                    event.key == Key.Escape -> {
                        when {
                            confirmClearFont -> confirmClearFont = false
                            activePanel != null -> closePanel()
                            translation.enabled -> translationSession.stop()
                            barsVisible -> setBarsVisible(false)
                            else -> onBack()
                        }
                        true
                    }
                    confirmClearFont || activePanel == ReaderPanel.SEARCH || activePanel == ReaderPanel.TOC -> false
                    event.key == Key.DirectionRight || event.key == Key.PageDown || event.key == Key.Spacebar -> turn(1)
                    event.key == Key.DirectionLeft || event.key == Key.PageUp -> turn(-1)
                    keyboardWindow && (event.key == Key.Menu || event.key == Key.Enter) -> {
                        closePanel()
                        setBarsVisible(!barsVisible)
                        true
                    }
                    else -> keyboardWindow && session.handleBoundaryKey(event.key, document?.textLength) { jumpToChar = it }
                }
            }
            .focusRequester(readerFocus)
            .focusable(),
    ) { layout ->
        val gestures = readerGestureInput(prefs, barsVisible, session::fontSize, session::brightness)
        val toggleBars: () -> Unit = { setBarsVisible(!barsVisible) }
        VolumeKeyPaging(
            prefs.volumeKeyPaging && prefs.pageMode != ReaderPageMode.SCROLL &&
                activePanel == null && !confirmClearFont && !confirmingTranslation,
        ) { forward ->
            session.userNavigated()
            if (forward) paper.nextPage() else paper.previousPage()
        }

        ReaderDocument(
            state = when (val current = loadState) {
                ReaderLoadState.Loading -> LoadState.Loading
                ReaderLoadState.Empty -> LoadState.Content(null)
                is ReaderLoadState.Error -> LoadState.Error(errorText(current.cause))
                is ReaderLoadState.Ready -> LoadState.Content(current.book.document)
            },
            themeColors = themeColors,
            onRetry = { session.load() },
            modifier = gestures.modifier.pointerInput(session, markerLookup, markerJump) {
                // 翻页动画结束前也可能收到远端位置。只观察手势，不消费事件。
                if (markerLookup == ReaderMarkerLookupState.CHECKING || markerJump != null) awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press || event.type == PointerEventType.Scroll) {
                            session.userNavigated()
                            break
                        }
                    }
                }
            }.tapZones(prefs.pageMode, paper, barsVisible, toggleBars) {
                setBarsVisible(false)
            },
        ) { original ->
            ReaderChapterPaper(
                state = paper,
                document = displayDocument ?: original,
                layout = layout,
                prefs = prefs,
                themeColors = themeColors,
                fontFamily = family,
                restoreOffset = session.progress.restoreOffset,
                jumpToChar = jumpToChar ?: searchJump ?: markerJump,
                onJumpHandled = onJumpHandled,
                onPosition = session::reportPosition,
                onOpenImage = onOpenImage,
                barsVisible = barsVisible,
                onCloseBars = { setBarsVisible(false) },
                onToggleBars = toggleBars,
                onPrevChapterRequest = { openChapter(-1, true) },
                onNextChapterRequest = { openChapter(1, true) },
                onFailure = onLayoutFailure,
                fixedWidth = keyboardWindow,
            )
        }

        if (activePanel == ReaderPanel.TOC) {
            // 点击正文只收起目录，避免触发翻页或隐藏仍可切换的工具栏。
            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { closePanel() } })
        }

        val topBarVisible = barsVisible || loadState is ReaderLoadState.Error || loadState is ReaderLoadState.Empty
        ReaderBar(visible = topBarVisible, top = true) {
            ReaderTopBar(
                themeColors = themeColors,
                title = book?.title ?: stringResource(Res.string.reader_title_default),
                isOffline = session.offline,
                isBookmarked = actions.bookmarked,
                isMarked = markState.isOn,
                markerLookup = markerLookup,
                isWatchlisted = actions.watching == true,
                canWatch = actions.watching != null && (book?.seriesId ?: 0) > 0,
                onBack = onBack,
                onOpenDetail = openDetail,
                onToggleBookmark = actions.bookmark,
                onToggleMark = session::toggleMark,
                onToggleWatchlist = actions.watch,
                translating = translation.enabled,
                onTranslation = if (book == null) null else {
                    {
                        closePanel()
                        if (translation.enabled) translationSession.stop()
                        else translationSession.requestConsent()
                    }
                },
            )
        }

        ReaderStatusBar(book?.title.orEmpty(), paper.pageInfo, themeColors)

        ReaderTranslationLayer(
            translation, themeColors, prefs.fontSize,
            visible = book != null && activePanel == null,
            controlsVisible = barsVisible,
            onMove = translationSession::move,
            onRetry = translationSession::retry,
            onClose = translationSession::stop,
        )

        ReaderBar(visible = barsVisible, top = false) {
            ReaderBottomToolBar(
                themeColors = themeColors,
                paper = paper,
                pageMode = prefs.pageMode,
                percentage = percentage,
                documentLength = document?.textLength,
                activePanel = activePanel,
                onTogglePanel = togglePanel,
                onJump = { session.userNavigated(); jumpToChar = it },
                canPrevChapter = toc.adjacentChapter(tocIndex, -1) != null,
                canNextChapter = toc.adjacentChapter(tocIndex, 1) != null,
                onPrevChapter = { openChapter(-1) },
                onNextChapter = { openChapter(1) },
                tocContent = { enabled ->
                    ReaderTocPanel(
                        toc = toc,
                        tocLoading = tocLoading,
                        currentIndex = tocIndex,
                        themeColors = themeColors,
                        enabled = enabled,
                        onJumpToChar = { session.userNavigated(); jumpToChar = it },
                        onOpenNovel = { id -> toc.firstOrNull { it.novelId == id }?.let { onOpenChapter(it, false) } },
                        onClose = closePanel,
                    )
                },
                searchContent = { enabled ->
                    ReaderSearchPanel(
                        query = search.query,
                        onQueryChange = { session.userNavigated(); session.search.search(it) },
                        pending = search.pending,
                        matchCount = search.matches.size,
                        searchIndex = search.index,
                        onPrev = { session.search.move(-1) },
                        onNext = { session.search.move(1) },
                        themeColors = themeColors,
                        enabled = enabled,
                    )
                },
                appearanceContent = { enabled ->
                    ReaderSettingsPanel(
                        prefs = prefs,
                        effectiveTheme = effectiveTheme,
                        themeColors = themeColors,
                        showChineseConvert = prefs.showChineseConvert(systemLanguage),
                        enabled = enabled,
                        onFontSizeChange = { session.fontSize(it) },
                        onLineHeightChange = { value -> session.previewSlider(ReaderPrefsState::lineHeight) { it.copy(lineHeight = value) } },
                        onFontFamilyChange = { value ->
                            if (value == "custom" && prefs.customFontPath.isBlank() && keyboardWindow) onImportFont()
                            else session.edit { it.copy(fontFamily = value) }
                        },
                        onFontWeightChange = { value -> session.previewSlider(ReaderPrefsState::fontWeight) { it.copy(fontWeight = value) } },
                        onParagraphIndentChange = { value -> session.previewSlider(ReaderPrefsState::paragraphIndent) { it.copy(paragraphIndent = value) } },
                        onParagraphSpacingChange = { value -> session.previewSlider(ReaderPrefsState::paragraphSpacing) { it.copy(paragraphSpacing = value) } },
                        onLetterSpacingChange = { value -> session.previewSlider(ReaderPrefsState::letterSpacing) { it.copy(letterSpacing = value) } },
                        onThemeChange = { value -> session.edit { it.copy(readerTheme = value, followSystem = false) } },
                        onPageModeChange = { value -> session.edit { it.copy(pageMode = value) } },
                        onDualPageModeChange = { value -> session.edit { it.copy(dualPageMode = value) } },
                        onBrightnessChange = { value -> session.previewSlider(ReaderPrefsState::brightness) { it.withBrightness(value) } },
                        onSliderFinished = session::finishSliders,
                        onFollowSystemChange = { value -> session.edit { it.copy(followSystem = value) } },
                        onVolumeKeyPagingChange = if (LocalVolumeKeyDispatcher.current == null) null else {
                            { value -> session.edit { it.copy(volumeKeyPaging = value) } }
                        },
                        onResetTypography = { session.edit(change = ReaderEdit.ResetTypography) },
                        onChineseConvertChange = { value -> session.edit { it.copy(chineseConvert = value) } },
                        onImportFont = onImportFont,
                        onClearFont = { confirmClearFont = true },
                    )
                },
            )
        }

        ReaderGestureHud(gestures)
        val showGestureHint = tours.visible(Tour.READER) && !translation.enabled && !confirmingTranslation &&
            book != null && displayDocument != null && activePanel == null && !confirmClearFont && !barsVisible
        ReaderGestureHints(showGestureHint, prefs, themeColors) { tours.finish(Tour.READER) }
        overlay(barsVisible, showGestureHint)
    }

    if (confirmingTranslation) {
        // 只接受弹窗展示过的配置。切换服务、语言或账号后，旧确认自动失效。
        val revision = translation.revision
        ReaderTranslationConsent(
            state = translation,
            local = session.offline,
            onConfirm = {
                setBarsVisible(false)
                translationSession.start(revision, session.progress.visibleOffset.value)
            },
            onDismiss = { translationSession.dismiss(revision) },
        )
    }

    if (confirmClearFont) {
        ConfirmDialog(
            title = stringResource(Res.string.reader_settings_clear_font_title),
            message = stringResource(Res.string.reader_settings_clear_font_message),
            confirmText = stringResource(Res.string.reader_settings_clear),
            onConfirm = {
                onClearFont()
                confirmClearFont = false
            },
            onDismiss = { confirmClearFont = false },
        )
    }
}
