package com.pixiv.reader.shared.browse

import androidx.compose.runtime.*
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.shared.Page
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.jetbrains.compose.resources.stringResource

/** 查询条件变化时取消旧请求，同一条件下刷新失败则保留已显示内容。 */
internal class SiteRequest<T> {
    var result by mutableStateOf<LoadState<T>>(LoadState.Loading)
    var refreshing by mutableStateOf(false)
    var revision by mutableIntStateOf(0)
        private set

    fun reload() {
        if (!refreshing) revision++
    }
}

@Composable
internal fun <T> siteRequest(vararg keys: Any?, enabled: Boolean = true, fetch: suspend () -> T): SiteRequest<T> {
    val app = LocalApp.current
    val request = remember(*keys, enabled) { SiteRequest<T>() }
    LaunchedEffect(request, request.revision) {
        if (!enabled) return@LaunchedEffect
        request.refreshing = request.result is LoadState.Content
        if (!request.refreshing) request.result = LoadState.Loading
        try {
            val value = fetch()
            currentCoroutineContext().ensureActive()
            request.result = LoadState.Content(value)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            if (request.refreshing) app.message(Res.string.desktop_failed)
            else request.result = LoadState.Error()
        } finally {
            request.refreshing = false
        }
    }
    return request
}

internal class SiteList<T>(val state: PagedUiState<T>, val retry: () -> Unit, val more: () -> Unit)

@Composable
internal fun <T> siteList(
    vararg keys: Any?,
    enabled: Boolean = true,
    id: (T) -> Any,
    fetch: suspend (String?) -> Page<T>,
): SiteList<T> {
    var items by remember(*keys, enabled) { mutableStateOf(emptyList<T>()) }
    var cursor by remember(*keys, enabled) { mutableStateOf<String?>(null) }
    var next by remember(*keys, enabled) { mutableStateOf<String?>(null) }
    val seen = remember(*keys, enabled) { mutableSetOf<String>() }
    val request = siteRequest(*keys, cursor, enabled = enabled) {
        val page = fetch(cursor)
        currentCoroutineContext().ensureActive()
        cursor?.let(seen::add)
        items = (items + page.items).distinctBy(id)
        next = page.cursor?.takeIf { it.isNotEmpty() && it !in seen }
    }
    val loading = enabled && request.result is LoadState.Loading
    val failed = request.result is LoadState.Error
    val state = PagedUiState(
        items, loading && items.isEmpty(), loading && items.isNotEmpty(), next != null,
        if (failed) stringResource(Res.string.load_more_failed_retry) else null,
    )
    return SiteList(state, request::reload) {
        if (failed) request.reload() else if (!loading && next != null) cursor = next
    }
}
