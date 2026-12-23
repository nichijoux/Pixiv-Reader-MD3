package com.pixiv.reader.feature.reader.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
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
    val online = route.source.isBlank() && route.id > 0
    val work = app.shown(book.work ?: Work(route.id, Kind.NOVEL, book.title, Creator(0, book.author), book.cover))
    val sync = remember(app.catalog, route.id) {
        ReaderMarkerSync(sessionScope) { app.catalog.mark(route.id, it) }
    }
    val marked by sync.state.collectAsState()
    var lookup by remember(sync) { mutableStateOf(ReaderMarkerLookupState.CHECKING) }
    val page = estimateOfficialPage(anchor, book.document.textLength, work.pageCount)
    LaunchedEffect(sync, lookup) {
        if (!online || lookup != ReaderMarkerLookupState.CHECKING) return@LaunchedEffect
        try {
            sync.restore(app.catalog.marker(route.id))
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
        DisposableEffect(sync) { onDispose { sync.flush() } }
    }
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(motion.fastEffectsSpec<IntOffset>()) { -it } + fadeIn(motion.fastEffectsSpec()),
        exit = slideOutVertically(motion.fastEffectsSpec<IntOffset>()) { -it } + fadeOut(motion.fastEffectsSpec()),
        modifier = Modifier.align(Alignment.TopCenter),
    ) {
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
                if (lookup == ReaderMarkerLookupState.FAILED) {
                    lookup = ReaderMarkerLookupState.CHECKING
                } else if (lookup == ReaderMarkerLookupState.READY && !marked.inFlight) {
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
