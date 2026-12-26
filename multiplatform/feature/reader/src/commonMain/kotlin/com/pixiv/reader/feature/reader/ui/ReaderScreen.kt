package com.pixiv.reader.feature.reader.ui

import com.pixiv.reader.core.common.config.ReaderEdit
import com.pixiv.reader.core.common.config.Tour
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import com.pixiv.reader.core.common.config.ReaderDualPageMode
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.reader.state.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

@Composable
fun ReaderScreen(route: Destination.Reader, source: BookSource, fonts: ReaderFonts?, sessionScope: CoroutineScope) {
    val app = LocalApp.current
    val saved by app.library.preferences.collectAsState()
    val account by app.accounts.state.collectAsState()
    val translator = app.translations
    val scope = rememberCoroutineScope()
    val session = remember(route, source, app, account.generation, account.connectionVersion) {
        val current = app.connectionCheck()
        val generation = account.generation
        val local = route.source.isNotEmpty()
        ReaderSession(
            parent = scope,
            novelId = route.id,
            offline = local,
            current = current,
            account = { generation == app.accounts.state.value.generation },
            read = { id ->
                val book = source.read(id, route.source)
                if (local) book.copy(sourceKey = route.source) else book
            },
            directory = app.catalog::chapterDirectory,
            chapter = { ReaderTocItem(it.title, it.id) },
            filters = app.library.preferences.map { it.feedFilter(Query(Feed.SERIES)) },
            restore = { app.library.readingPlace(route.id, route.source) },
            stage = { place, anchor ->
                app.library.savePosition(place.copy(offset = anchor))
                app.library::flushPositions
            },
            writeScope = sessionScope,
            saveDelay = 350,
            recordOnExit = false,
            restoreMarkerPosition = false,
            visible = { local || it.work?.allowedBy(app.library.preferences.value) != false },
            marker = ReaderMarkerSync(sessionScope, current = { !local && route.id > 0 && current() }) {
                app.catalog.mark(route.id, it)
            },
            lookupMarker = { app.catalog.marker(route.id) },
            markResult = { result ->
                result.onSuccess {
                    app.message(if (it) Res.string.reader_msg_mark_added else Res.string.reader_msg_mark_removed)
                }.onFailure { app.failure(it) }
            },
            translator = translator,
            converter = ReaderDocumentConverter(source::convert),
            initial = saved.readerPreferences(),
            preferences = app.library.preferences.map { it.readerPreferences() }.distinctUntilChanged(),
            persist = { edit -> app.runTask { app.changePreferences { it.editReader(edit) } } },
        )
    }
    DisposableEffect(session) {
        session.load(route.toEnd)
        onDispose {
            session.flush()
            session.close()
        }
    }
    val state by session.state.collectAsState()
    val book = (state as? ReaderLoadState.Ready)?.book
    val error = if (route.source.isEmpty()) Res.string.reader_error_load_failed else Res.string.reader_error_local_file
    if (book == null) {
        Column {
            PageBar(route.title, app.back)
            Feedback(error, loading = state == ReaderLoadState.Loading, retry = { session.load() })
        }
        return
    }
    if (route.source.isEmpty() && book.work?.allowedBy(saved) == false) {
        Column {
            PageBar(route.title, app.back)
            Feedback(Res.string.content_filtered_empty)
        }
        return
    }
    var font by remember(fonts) { mutableStateOf<FontFamily?>(null) }
    LaunchedEffect(fonts) {
        try {
            font = fonts?.currentFont()
        } catch (e: CancellationException) { throw e } catch (error: Exception) {
            app.failure(error)
        }
    }
    val stored by session.prefs.collectAsState()
    val prefs = remember(stored, font) {
        stored.copy(customFontPath = if (font == null) "" else "local").forDisplay(font != null)
    }
    val family = if (prefs.fontFamily == "custom" && font != null) rememberReaderFontFamily("custom", font)
        else LocalCjkFallback.current ?: rememberReaderFontFamily(prefs.fontFamily)
    val initialWatch by session.watched.collectAsState()
    val watching = app.watchState(book.seriesId, novel = true, initial = initialWatch == true)
    val online = !session.offline && route.id > 0L
    val work = app.shown(book.work ?: Work(route.id, Kind.NOVEL, book.title, Creator(0, book.author), book.cover))
    Box(Modifier.fillMaxSize()) {
        key(session) {
            ReaderSurface(
                session = session,
                prefs = prefs,
                family = family,
                systemLanguage = androidx.compose.ui.text.intl.Locale.current.language,
                bookmarked = work.bookmarked,
                watched = watching.isOn.takeIf { online && initialWatch != null && !watching.inFlight },
                showHints = Tour.READER.visible(saved.seenTours),
                onDismissHint = { app.completeTour(Tour.READER) },
                onBack = app.back,
                onOpenChapter = { item, end -> app.navigate(Destination.Reader(item.novelId, title = item.title, toEnd = end)) },
                onOpenImage = { url ->
                    val image = Work(0, Kind.ILLUST, book.title, Creator(0, book.author), url, pages = listOf(url))
                    app.navigate(Destination.Viewer(image))
                },
                onOpenDetail = if (online) ({ app.navigate(Destination.Detail(work)) }) else null,
                onBookmark = { app.bookmark(work, !work.bookmarked, app.library.preferences.value.privateFavorites) },
                onWatch = { if (online) book.seriesId?.let { app.watch(it, novel = true, !watching.isOn) } },
                onImportFont = {
                    app.runTask {
                        font = fonts?.importFont() ?: return@runTask
                        app.changePreferences { it.copy(fontFamily = "custom") }
                    }
                },
                onClearFont = {
                    app.runTask {
                        fonts?.clearFont()
                        font = null
                        app.changePreferences { it.copy(fontFamily = "serif") }
                    }
                },
                onLayoutFailure = { app.message(Res.string.reader_error_load_failed) },
                errorText = { localizedString(error) },
                keyboardWindow = true,
            )
        }
        if (prefs.brightness < 1f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 1f - prefs.brightness)))
        }
    }
}

internal fun Preferences.readerPreferences() = ReaderPrefsState(
    fontSize = readerSize.toFloat(), readerTheme = ReaderThemeMode.from(readerTheme),
    pageMode = ReaderPageMode.from(readerMode), lineHeight = lineSpacing, fontFamily = fontFamily,
    dualPageMode = ReaderDualPageMode.from(effectiveDualMode),
    fontWeight = readerWeight, paragraphIndent = readerIndent, paragraphSpacing = paragraphSpacing,
    brightness = readerBrightness, manualBrightness = readerManualBrightness, followSystem = readerFollowSystem,
    chineseConvert = convert, letterSpacing = letterSpacing, appLanguage = language,
)

private fun Preferences.editReader(edit: ReaderEdit): Preferences {
    val old = readerPreferences()
    val next = edit.apply(old)
    val reset = edit === ReaderEdit.ResetTypography
    val dualChanged = reset || old.dualPageMode != next.dualPageMode
    return copy(
        readerSize = next.fontSize.roundToInt(), readerTheme = next.readerTheme.value,
        readerMode = next.pageMode.value, lineSpacing = next.lineHeight, fontFamily = next.fontFamily,
        readerWeight = next.fontWeight, readerIndent = next.paragraphIndent,
        paragraphSpacing = next.paragraphSpacing, letterSpacing = next.letterSpacing,
        readerBrightness = next.brightness, readerManualBrightness = next.manualBrightness,
        readerFollowSystem = next.followSystem, convert = next.chineseConvert,
        dualPage = if (dualChanged) next.dualPageMode.value != 0 else dualPage,
        readerDualMode = if (dualChanged) next.dualPageMode.value else readerDualMode,
        importedReaderSize = if (reset || next.fontSize != old.fontSize) null else importedReaderSize,
        importedLineSpacing = if (reset || next.lineHeight != old.lineHeight) null else importedLineSpacing,
    )
}
