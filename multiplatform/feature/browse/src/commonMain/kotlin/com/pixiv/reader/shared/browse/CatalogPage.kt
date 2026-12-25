package com.pixiv.reader.shared.browse

import androidx.compose.runtime.*
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** 将桌面端的分页控制器转换为平板端的列表输入，保留各个页签已经加载的内容。 */
internal class CatalogPage(
    val state: PagedUiState<Work>,
    val retry: () -> Unit,
    val more: () -> Unit,
    val refreshing: Boolean,
)

@Composable
internal fun catalogPage(query: Query, results: Results, current: Boolean = true): CatalogPage {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val controller = rememberFeedController(query, prefs, results)
    val feed by controller.collectFeedState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(controller, current, results.refresh) {
        if (current) {
            controller.select(current, results.refresh != results.applied)
            results.applied = results.refresh
        }
    }
    val error = if (feed.error) stringResource(Res.string.load_more_failed_retry) else null
    val state = PagedUiState(
        items = feed.items, isLoading = !feed.loaded && !feed.error,
        isLoadingMore = feed.busy && feed.loaded, hasMore = current && feed.cursor != null, error = error,
    )
    return CatalogPage(
        state, { scope.launch { controller.load() } }, { scope.launch { controller.load(true) } },
        refreshing = feed.busy && results.refresh != results.applied,
    )
}
