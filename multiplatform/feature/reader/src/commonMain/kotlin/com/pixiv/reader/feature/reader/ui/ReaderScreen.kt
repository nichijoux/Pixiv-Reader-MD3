package com.pixiv.reader.feature.reader.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.ReaderDualPageMode
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.reader.data.NovelTextSearch
import com.pixiv.reader.feature.reader.data.translateReaderChunks
import com.pixiv.reader.feature.reader.state.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun ReaderScreen(route: Destination.Reader, source: BookSource, fonts: ReaderFonts?, sessionScope: CoroutineScope) {
    val app = LocalApp.current
    val saved by app.library.preferences.collectAsState()
    var book by remember(route) { mutableStateOf<Book?>(null) }
    var position by remember(route) { mutableIntStateOf(0) }
    var error by remember(route) { mutableStateOf(false) }
    var attempt by remember(route) { mutableIntStateOf(0) }
    LaunchedEffect(source, route, saved.convert, attempt) {
        error = false
        try {
            val item = source.read(route.id, route.source, saved.convert)
            if (book == null) position = if (route.toEnd) item.document.textLength
                else app.library.position(route.id, route.source).coerceIn(0, item.document.textLength)
            book = item
        } catch (e: CancellationException) { throw e } catch (_: Exception) { error = true }
    }
    val current = book
    if (current == null) {
        Column {
            PageBar(route.title, app.back)
            Feedback(if (route.source.isEmpty()) Res.string.reader_error_load_failed else Res.string.reader_error_local_file,
                loading = !error, retry = { attempt++ })
        }
        return
    }
    if (route.source.isEmpty() && current.work?.allowedBy(saved) == false) {
        Column { PageBar(route.title, app.back); Feedback(Res.string.content_filtered_empty) }
        return
    }
    LaunchedEffect(route, position) {
        delay(350)
        app.runTask { app.library.flushPositions() }
    }
    DisposableEffect(route) {
        onDispose {
            app.runTask { app.library.flushPositions() }
        }
    }
    ReaderPaper(route, current, saved, position, fonts, sessionScope) { offset, percentage, chapterOrder ->
        position = offset.coerceIn(0, current.document.textLength)
        app.library.savePosition(ReadingPlace(route.id, route.source, position, current.title, percentage,
            current.cover, current.seriesId ?: 0, chapterOrder))
    }
}

@Composable
private fun ReaderPaper(
    route: Destination.Reader,
    book: Book,
    settings: Preferences,
    anchor: Int,
    fonts: ReaderFonts?,
    sessionScope: CoroutineScope,
    savePosition: (Int, Int, Int) -> Unit,
) {
    val app = LocalApp.current
    var font by remember(fonts) { mutableStateOf<FontFamily?>(null) }
    LaunchedEffect(fonts) {
        try {
            font = fonts?.currentFont()
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            app.message(Res.string.desktop_failed)
        }
    }
    var gestureSize by remember(settings.readerSize) { mutableFloatStateOf(settings.readerSize.toFloat()) }
    var gestureBrightness by remember(settings.readerBrightness) { mutableFloatStateOf(settings.readerBrightness) }
    val prefs = remember(settings, font, gestureSize, gestureBrightness) {
        settings.readerPreferences().copy(
            customFontPath = if (font == null) "" else "local",
            fontSize = gestureSize,
            brightness = gestureBrightness,
        )
    }
    val effective = when {
        !prefs.followSystem -> prefs.readerTheme
        isSystemInDarkTheme() -> ReaderThemeMode.NIGHT
        else -> ReaderThemeMode.PAPER
    }
    val theme = readerThemeColors(effective)
    var bars by remember { mutableStateOf(false) }
    var watched by remember(book.seriesId) { mutableStateOf<Boolean?>(null) }
    var spreadsForSeek by remember(book.document) { mutableStateOf(emptyList<ReaderSpread>()) }
    val document = book.document
    val translator = app.catalog.translations
    val translateScope = rememberCoroutineScope()
    val translationSession = remember(translator, document, route) {
        ReaderTranslationController(
            scope = translateScope, settings = translator.settings, currentDocument = { document },
            language = translator::language, endpointHost = translator::host,
        ) { text, approved, target ->
            translateReaderChunks(text, approved.providerEnum) { chunk ->
                translator.translate(chunk, target, approved)
            }
        }
    }
    val translation by translationSession.state.collectAsState()
    val translationSettings by translator.settings.collectAsState()
    var consent by remember(translationSession) { mutableStateOf<Long?>(null) }
    val confirming = consent == translation.revision
    LaunchedEffect(translationSession, translationSettings, settings.language) { translationSession.refreshConsent() }
    LaunchedEffect(translationSession, anchor) { translationSession.follow(anchor) }
    DisposableEffect(translationSession) { onDispose { translationSession.stop() } }
    var panel by remember { mutableStateOf<ReaderPanel?>(null) }
    var jump by remember { mutableStateOf<Int?>(null) }
    var pageInfo by remember { mutableStateOf(0 to 0) }
    var series by remember(book.seriesId) { mutableStateOf(emptyList<ReaderTocItem>()) }
    var loading by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var matches by remember { mutableStateOf(emptyList<Int>()) }
    var match by remember { mutableIntStateOf(-1) }
    var searching by remember { mutableStateOf(false) }
    val controls = remember { TurnActions() }
    val progress = remember(document) { ReaderProgress().apply { update(document, anchor, anchor == document.textLength) } }
    val focus = remember { FocusRequester() }
    val scrolling = prefs.pageMode == ReaderPageMode.SCROLL
    val headings = remember(document) {
        document.blocks.filterIsInstance<NovelBlock.Heading>().map { ReaderTocItem(it.text, charOffset = it.startChar) }
    }
    val toc = series.ifEmpty { headings }
    val currentIndex = if (series.isEmpty()) headings.headingIndexAt(anchor) else series.indexOfFirst { it.novelId == route.id }
    fun openChapter(index: Int, toEnd: Boolean = false) {
        val entry = toc.getOrNull(index) ?: return
        if (entry.novelId == -1L) jump = entry.charOffset
        else app.navigate(Destination.Reader(entry.novelId, title = entry.title, toEnd = toEnd))
    }
    fun turn(direction: Int) {
        if (scrolling) {
            jump = (anchor + direction * controls.step).coerceIn(0, document.textLength)
        } else if (direction < 0) controls.prev() else controls.next()
    }
    val openImage: (String) -> Unit = { url ->
        app.navigate(Destination.Viewer(Work(0, Kind.ILLUST, book.title, Creator(0, book.author), url, pages = listOf(url))))
    }
    LaunchedEffect(book.seriesId, settings.hideAdult, settings.hideAi, settings.mutedTags, settings.blockedUsers, settings.blockedWorks) {
        val id = book.seriesId ?: return@LaunchedEffect
        if (route.source.isNotEmpty()) return@LaunchedEffect
        loading = true
        series = emptyList()
        try {
            val directory = app.catalog.seriesDirectory(id, settings)
            watched = directory.watched
            series = directory.chapters.map { ReaderTocItem(it.title, it.id) }
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            // 目录接口失败仍可正常阅读当前章节。
        } finally { loading = false }
    }
    LaunchedEffect(document, text) {
        searching = true
        match = -1
        delay(140)
        matches = withContext(Dispatchers.Default) { NovelTextSearch.search(document.fullText, text) { ensureActive() } }
        searching = false
        if (matches.isNotEmpty()) {
            match = 0
            jump = matches.first()
        }
    }
    fun find(direction: Int) {
        if (matches.isEmpty()) return
        match = (match + direction + matches.size) % matches.size
        jump = matches[match]
    }
    BackHandler(translation.enabled && panel == null) { translationSession.stop() }
    BackHandler(panel != null) { panel = null }
    LaunchedEffect(panel) { if (panel != ReaderPanel.SEARCH) focus.requestFocus() }
    val outline: @Composable (Boolean, Boolean) -> Unit = { docked, enabled ->
        ReaderTocPanel(toc, loading, currentIndex, theme, enabled, docked, { jump = it },
            { app.navigate(Destination.Reader(it)) }, { panel = null })
    }
    Box(Modifier.fillMaxSize().background(theme.background)) {
        CompositionLocalProvider(LocalContentColor provides theme.text) {
            ReaderWorkspace(prefs, panel == ReaderPanel.TOC, toc = { outline(true, true) },
                modifier = Modifier.fillMaxSize().background(theme.background).focusRequester(focus).onPreviewKeyEvent {
                    if (it.type != KeyEventType.KeyDown || panel == ReaderPanel.SEARCH || confirming) return@onPreviewKeyEvent false
                    when {
                        it.isCtrlPressed && it.key == Key.F -> { bars = true; panel = ReaderPanel.SEARCH }
                        it.key == Key.Menu || it.key == Key.Enter -> { panel = null; bars = !bars }
                        it.key == Key.DirectionLeft || it.key == Key.PageUp -> turn(-1)
                        it.key == Key.DirectionRight || it.key == Key.Spacebar || it.key == Key.PageDown -> turn(1)
                        it.key == Key.MoveHome -> jump = 0
                        it.key == Key.MoveEnd -> jump = document.textLength
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                }.focusable()) { layout ->
                val controlsVisible = bars && !layout.tocDocked
                val gestures = readerGestureInput(
                    prefs, controlsVisible,
                    onFontSizeChange = { size, persist ->
                        gestureSize = size
                        if (persist) app.runTask { app.changePreferences { it.copy(readerSize = size.toInt()) } }
                    },
                    onBrightnessChange = { level, persist ->
                        gestureBrightness = level
                        if (persist) app.runTask { app.changePreferences {
                            it.copy(readerBrightness = level, readerManualBrightness = level)
                        } }
                    },
                )
                val toggleBars = {
                    if (layout.tocDocked) panel = null
                    else {
                        bars = !bars
                        if (!bars) panel = null
                    }
                }
                val closeBars = { bars = false; panel = null }
                val taps = if (prefs.pageMode == ReaderPageMode.SIMULATION) Modifier else Modifier.tapZones(
                    isBarsVisible = { controlsVisible },
                    onToggleBars = toggleBars,
                    onCloseBars = closeBars,
                    onPrevPage = { if (!scrolling) turn(-1) },
                    onNextPage = { if (!scrolling) turn(1) },
                )
                BoxWithConstraints(Modifier.widthIn(max = layout.maxPaperWidth).fillMaxSize().align(Alignment.Center).then(gestures.modifier).then(taps)) {
                    val width = LocalDensity.current.readerTextWidth(constraints.maxWidth, layout.columns)
                    val height = (maxHeight - PAGE_V_PADDING * 2 - READER_STATUS_BAR_HEIGHT).coerceAtLeast(1.dp)
                    val family = if (prefs.fontFamily == "custom" && font != null) rememberReaderFontFamily("custom", font)
                        else LocalCjkFallback.current ?: rememberReaderFontFamily(prefs.fontFamily)
                    val style = rememberReaderTextStyle(prefs.fontSize, prefs.lineHeight, family, prefs.fontWeight,
                        prefs.paragraphIndent, prefs.letterSpacing)
                    val chapter = rememberChapterLayout(document, anchor, style, prefs.paragraphSpacing,
                        width, height, layout.columns, scrolling, fixedWidth = true,
                        onFailure = { app.message(Res.string.reader_error_load_failed) })
                    if (chapter == null) {
                        CircularProgressIndicator(Modifier.align(Alignment.Center), color = theme.secondary)
                    } else {
                        val spreads = chapter.spreads
                        SideEffect { spreadsForSeek = if (chapter.complete) spreads else emptyList() }
                        val pending = jump.takeIf { chapter.complete }
                        val report: (Int, Int) -> Unit = { i, n -> pageInfo = if (chapter.complete) i to n else 0 to 0 }
                        val changed: (Int, Int) -> Unit = { index, offset ->
                            if (progress.update(document, offset, chapter.complete && index == spreads.lastIndex)) {
                                savePosition(progress.restoreOffset, progress.percentage.value, currentIndex + 1)
                            }
                        }
                        if (scrolling) {
                            SideEffect { controls.step = (maxOf(1, constraints.maxHeight / 38) *
                                maxOf(1, constraints.maxWidth / 20)).coerceAtLeast(32) }
                            ScrollReaderContent(chapter.items, chapter.complete, constraints.maxHeight, anchor,
                                pending, { offset, end, scroll ->
                                    if (progress.update(document, offset, end, scroll)) savePosition(progress.restoreOffset, progress.percentage.value, currentIndex + 1)
                                },
                                report, openImage, { jump = null }, Modifier.fillMaxSize().padding(bottom = READER_STATUS_BAR_HEIGHT))
                        } else if (prefs.pageMode == ReaderPageMode.SIMULATION) {
                            SimulationPageContent(spreads = spreads, columns = layout.columns, pageHeight = height,
                                backgroundColor = theme.background, restoreCharOffset = anchor, jumpToChar = pending,
                                onPageChange = changed, onPageInfo = report, onOpenImage = openImage,
                                barsVisible = controlsVisible, onCloseBars = closeBars, onToggleBars = toggleBars,
                                onPrevChapterRequest = { openChapter(currentIndex - 1, toEnd = true) },
                                onNextChapterRequest = { openChapter(currentIndex + 1) }, onJumpHandled = { jump = null },
                                onBindTurnActions = { prev, next -> controls.prev = prev; controls.next = next },
                                modifier = Modifier.fillMaxSize())
                        } else if (spreads.isNotEmpty()) {
                            val pager = rememberPagerState(initialPage = spreads.indexForChar(anchor)) { spreads.size }
                            val scope = rememberCoroutineScope()
                            SideEffect {
                                controls.prev = { scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) } }
                                controls.next = { scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(spreads.lastIndex)) } }
                            }
                            PagerReaderContent(pager, spreads, height, restoreCharOffset = anchor, onPageChange = changed,
                                onPageInfo = report, jumpToChar = pending, onOpenImage = openImage,
                                onJumpHandled = { jump = null }, modifier = Modifier.fillMaxSize())
                        } else EmptyBox(stringResource(Res.string.reader_empty_content), Modifier.fillMaxSize())
                    }
                }
                ReaderHeader(
                    route, book, anchor, theme, controlsVisible, watched, onWatch = {
                        val id = book.seriesId
                        val previous = watched
                        if (id != null && previous != null) {
                            watched = null
                            app.runTask {
                                try {
                                    app.catalog.watch(id, true, !previous)
                                    watched = !previous
                                } catch (e: Exception) {
                                    watched = previous
                                    throw e
                                }
                            }
                        }
                    },
                    translating = translation.enabled,
                    onTranslate = {
                        panel = null
                        if (translation.enabled) translationSession.stop() else consent = translation.revision
                    },
                    sessionScope = sessionScope,
                )
                ReaderStatusBar(book.title, pageInfo, theme)
                ReaderTranslationLayer(
                    translation, theme, prefs.fontSize, visible = panel == null, controlsVisible = controlsVisible,
                    onMove = translationSession::move,
                    onRetry = translationSession::retry,
                    onClose = translationSession::stop,
                )
                val percentage by progress.percentage.collectAsState()
                val paged = !scrolling && pageInfo.second > 0
                val motion = MaterialTheme.motionScheme
                androidx.compose.animation.AnimatedVisibility(
                    visible = controlsVisible,
                    enter = slideInVertically(motion.fastEffectsSpec<IntOffset>()) { it } + fadeIn(motion.fastEffectsSpec()),
                    exit = slideOutVertically(motion.fastEffectsSpec<IntOffset>()) { it } + fadeOut(motion.fastEffectsSpec()),
                    modifier = Modifier.align(Alignment.BottomCenter).imePadding(),
                ) {
                    ReaderBottomToolBar(
                        themeColors = theme,
                        progressFraction = if (paged) (pageInfo.first + 0.5f) / pageInfo.second else percentage / 100f,
                        progressLabel = if (paged) "${pageInfo.first + 1} / ${pageInfo.second}" else "$percentage%",
                        activePanel = panel.takeUnless { layout.tocDocked },
                        onTogglePanel = { requested ->
                            if (panel == ReaderPanel.SEARCH) text = ""
                            panel = panel.toggle(requested)
                        },
                        onSeekFinished = { fraction ->
                            jump = if (paged && spreadsForSeek.isNotEmpty()) {
                                val target = (fraction * spreadsForSeek.size).toInt().coerceIn(spreadsForSeek.indices)
                                spreadsForSeek[target].startChar
                            } else (fraction * document.textLength).toInt().coerceIn(0, document.textLength)
                        },
                        canPrevChapter = currentIndex > 0,
                        canNextChapter = (series.isEmpty() || currentIndex >= 0) && currentIndex < toc.lastIndex,
                        onPrevChapter = { openChapter(currentIndex - 1) },
                        onNextChapter = { openChapter(currentIndex + 1) },
                        tocContent = { enabled -> outline(false, enabled) },
                        searchContent = { enabled ->
                            ReaderSearchPanel(text, { text = it }, searching, matches.size, match,
                                { find(-1) }, { find(1) }, theme, enabled)
                        },
                        appearanceContent = { enabled ->
                            AppearancePanel(prefs, effective, theme, enabled, fonts) { font = it }
                        },
                    )
                }
                ReaderGestureHud(gestures)
                ReaderGestureHints(
                    visible = "reader" !in settings.seenTours && !translation.enabled && panel == null &&
                        !confirming && !bars,
                    prefs = prefs,
                    themeColors = theme,
                    onDismiss = { app.completeTour("reader") },
                )
            }
        }
        if (prefs.brightness < 1f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 1f - prefs.brightness)))
        }
    }
    if (confirming) {
        val revision = translation.revision
        ReaderTranslationConsent(
            state = translation,
            local = route.source.isNotBlank(),
            onConfirm = {
                consent = null
                bars = false
                translationSession.start(revision, anchor)
            },
            onDismiss = { consent = null },
        )
    }
}

private class TurnActions {
    var prev: () -> Unit = {}
    var next: () -> Unit = {}
    var step: Int = 1
}

internal fun Preferences.readerPreferences() = ReaderPrefsState(
    fontSize = readerSize.toFloat(), readerTheme = ReaderThemeMode.from(readerTheme),
    pageMode = ReaderPageMode.from(readerMode), lineHeight = lineSpacing, fontFamily = fontFamily,
    dualPageMode = ReaderDualPageMode.from(effectiveDualMode),
    fontWeight = readerWeight, paragraphIndent = readerIndent, paragraphSpacing = paragraphSpacing,
    brightness = readerBrightness, manualBrightness = readerManualBrightness, followSystem = readerFollowSystem,
    chineseConvert = convert, letterSpacing = letterSpacing, appLanguage = language,
)
