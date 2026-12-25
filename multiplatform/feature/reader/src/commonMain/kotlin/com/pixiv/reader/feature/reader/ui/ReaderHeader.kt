package com.pixiv.reader.feature.reader.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.feature.reader.state.ReaderMarkerLookupState
import com.pixiv.reader.feature.reader.state.ReaderMarkerSync
import com.pixiv.reader.feature.reader.state.estimateOfficialPage
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun BoxScope.ReaderHeader(
    route: Destination.Reader,
    book: Book,
    anchor: Int,
    colors: ReaderThemeColors,
    visible: Boolean,
    watched: Boolean?,
    onWatch: () -> Unit,
    translating: Boolean,
    onTranslate: () -> Unit,
    sessionScope: CoroutineScope,
) {
    val app = LocalApp.current
    val online = route.source.isEmpty() && route.id > 0
    val work = app.shown(book.work ?: Work(route.id, Kind.NOVEL, book.title, Creator(0, book.author), book.cover))
    val account by app.accounts.state.collectAsState()
    val sync = remember(app.catalog, route, account.generation, account.connectionVersion) {
        val current = app.connectionCheck()
        ReaderMarkerSync(sessionScope, current = { online && current() }) { app.catalog.mark(route.id, it) }
    }
    val marked by sync.state.collectAsState()
    var lookup by remember(sync) { mutableStateOf(ReaderMarkerLookupState.CHECKING) }
    val page = estimateOfficialPage(anchor, book.document.textLength, work.pageCount)
    LaunchedEffect(sync, lookup) {
        if (!sync.active || lookup != ReaderMarkerLookupState.CHECKING) return@LaunchedEffect
        try {
            val found = app.catalog.marker(route.id)
            if (!sync.active) return@LaunchedEffect
            sync.restore(found)
            lookup = ReaderMarkerLookupState.READY
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            lookup = ReaderMarkerLookupState.FAILED
        }
    }
    if (online) {
        val initial = remember(sync) { page }
        var moved by remember(sync) { mutableStateOf(false) }
        LaunchedEffect(sync, page) {
            if (page != initial) moved = true
            sync.schedule(page, userInitiated = moved)
        }
    }
    DisposableEffect(sync) { onDispose { sync.close() } }
    ReaderBar(visible = visible, top = true) {
        ReaderTopBar(
            themeColors = colors,
            title = book.title,
            isOffline = !online,
            isBookmarked = work.bookmarked,
            isMarked = marked.isOn,
            markerLookup = lookup,
            isWatchlisted = watched == true,
            canWatch = book.seriesId != null && watched != null,
            onBack = app.back,
            onOpenDetail = if (online) ({ app.navigate(Destination.Detail(work)) }) else null,
            onToggleBookmark = { app.bookmark(work, !work.bookmarked, app.library.preferences.value.privateFavorites) },
            onToggleMark = {
                if (sync.active && lookup == ReaderMarkerLookupState.FAILED) {
                    lookup = ReaderMarkerLookupState.CHECKING
                } else if (sync.active && lookup == ReaderMarkerLookupState.READY && !marked.inFlight) {
                    val previous = marked
                    val add = !previous.isOn
                    sync.state.value = if (add) ToggleUiState.TURNING_ON else ToggleUiState.TURNING_OFF
                    app.runTask {
                        try {
                            sync.set(if (add) page else null)
                            sync.state.value = ToggleUiState.from(add)
                            app.message(if (add) Res.string.reader_msg_mark_added else Res.string.reader_msg_mark_removed)
                        } catch (e: Exception) {
                            sync.state.value = previous
                            throw e
                        }
                    }
                }
            },
            onToggleWatchlist = onWatch,
            translating = translating,
            onTranslation = onTranslate,
        )
    }
}
