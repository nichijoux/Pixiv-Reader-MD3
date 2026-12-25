package com.pixiv.reader.shared.browse

import androidx.compose.runtime.*
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.SiteSection
import com.pixiv.reader.core.common.model.PageWindow
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.common.model.ComicTile
import com.pixiv.reader.core.network.comic.ComicSource
import com.pixiv.reader.feature.comic.state.comicResultPage
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.jetbrains.compose.resources.stringResource

internal class ComicResults(val state: PagedUiState<ComicTile>, val retry: () -> Unit, val more: () -> Unit)

@Composable
internal fun comicResults(site: ComicSource, query: String, revision: Int) = key(site, query, revision) {
    val enabled = query.isNotEmpty()
    val scope = rememberCoroutineScope()
    val request = remember { SiteSection<Unit>(scope) }
    val result by request.result.collectAsState()
    var items by remember { mutableStateOf(emptyList<ComicTile>()) }
    var next by remember { mutableStateOf<String?>(null) }
    val seen = remember { mutableSetOf<String>() }
    val known = remember { mutableSetOf<Long>() }
    val load = {
        request.load {
            val window = PageWindow(next, seen, known, ComicTile::id, { it.id > 0 })
            while (true) {
                val page = comicResultPage(query, window.cursor, site::find)
                currentCoroutineContext().ensureActive()
                if (!window.append(page.items, page.next)) break
            }
            seen.addAll(window.consumed)
            known.addAll(window.keys)
            items = items + window.items
            next = window.cursor
        }
    }
    LaunchedEffect(request) { if (enabled) load() }
    val loading = enabled && result is LoadState.Loading
    val failed = result is LoadState.Error
    val state = PagedUiState(
        items, loading && items.isEmpty(), loading && items.isNotEmpty(), next != null,
        if (failed) stringResource(Res.string.load_more_failed_retry) else null,
    )
    ComicResults(state, load) { if (!loading && next != null) load() }
}
