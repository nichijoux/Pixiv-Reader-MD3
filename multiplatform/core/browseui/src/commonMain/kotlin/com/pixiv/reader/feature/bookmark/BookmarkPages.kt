package com.pixiv.reader.feature.bookmark

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.pixiv.reader.core.interaction.BatchOperation
import com.pixiv.reader.core.interaction.BatchResult
import com.pixiv.reader.core.interaction.WorkBatch
import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ui.component.list.asPage
import com.pixiv.reader.core.ui.component.list.RefreshHapticEffect
import kotlinx.coroutines.CoroutineScope
import com.pixiv.reader.core.ui.component.list.PagedFeedLayout
import com.pixiv.reader.core.ui.component.list.FeedPage
import com.pixiv.reader.core.ui.component.list.ResultCard
import com.pixiv.reader.core.ui.component.list.SelectableResults
import com.pixiv.reader.core.ui.component.input.PageSelection
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import com.pixiv.reader.core.common.model.optional
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.layout.FeedPager
import com.pixiv.reader.core.ui.component.layout.WorkDetailOverlay
import com.pixiv.reader.core.ui.component.layout.WorkDetailState
import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.shared.design.BackHandler
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T : Any> BookmarkScreen(
    collection: BookmarkCollection<T>,
    scope: CoroutineScope,
    batch: WorkBatch,
    onBack: () -> Unit,
    onOpen: (T) -> Unit,
    loadTags: suspend (Boolean, Boolean) -> List<String>,
    removed: (() -> Unit) -> Unit,
    failed: (Throwable) -> Unit,
    report: suspend (BatchOperation, BatchResult<Long>) -> Unit,
    detailPane: @Composable (WorkDetailTarget, T?, () -> Unit) -> Unit,
    notifications: @Composable (Modifier) -> Unit = {},
    showFilters: Boolean = true,
    visible: ((T) -> Boolean)? = null,
    queueImages: ((List<T>, Set<Long>) -> Unit)? = null,
    download: (suspend (T) -> Unit)? = null,
    downloadHint: String? = null,
    grid: LazyStaggeredGridState? = null,
    list: LazyListState? = null,
    card: @Composable (T, List<T>, Modifier, Boolean, (() -> Unit)?, () -> Unit, (Boolean) -> Unit) -> Unit,
) {
    val query by collection.query.collectAsState()
    val revision by collection.revision.collectAsState()
    val detail = rememberWorkDetailState(query)
    val page = collection.page(query)
    val frame by key(page) { page.state.collectAsState() }
    val targets = remember(frame.items, visible) {
        val items = visible?.let { frame.items.filter(it) } ?: frame.items
        items.associateBy { collection.work(it).id }
    }
    var selection by remember(query) { mutableStateOf<PageSelection<Long>?>(null) }
    val active = selection
    fun leave() { selection = null }
    LaunchedEffect(collection, query) { collection.load(scope, query) }
    LaunchedEffect(detail.selected, targets) {
        if (frame.hasPage) detail.closeIfMissing(targets.keys)
    }
    val open: (Long) -> Unit = { id -> targets[id]?.let(onOpen) }
    BookmarkScaffold(
        detail, active != null, showFilters && targets.isNotEmpty(),
        onSelectionChange = { selection = if (it) PageSelection() else null },
        onBack, open, open, notifications,
        detailPane = { detailPane(it, targets[it.id], detail::close) },
    ) { openIllust, openNovel ->
        BookmarkPages(
            query, collection::select, active != null, loadTags, revision, showFilters,
            selectionBar = { tags ->
                if (active != null) {
                    fun submit(action: BatchOperation, ids: Set<Long>, draft: BookmarkDraft) {
                        collection.submit(scope, batch, action, ids, draft, download,
                            remaining = { left ->
                                if (active === selection) {
                                    active.keys = left
                                    if (left.isEmpty()) leave()
                                }
                            },
                            report = { report(action, it) },
                        )
                    }
                    BookmarkBatchBar(
                        active, targets.keys, query, query.privateOnly,
                        loadTags = { if (it == query.privateOnly && tags.isNotEmpty()) tags else loadTags(query.novel, it) },
                        leave = ::leave, batch = batch, downloadHint = downloadHint,
                        onDownload = when {
                            download != null -> { ids -> submit(BatchOperation.DOWNLOAD, ids, BookmarkDraft(false)) }
                            !query.novel && queueImages != null -> { ids ->
                                queueImages(frame.items, ids)
                                leave()
                            }
                            else -> null
                        },
                        onConfirm = ::submit,
                    )
                }
            },
        ) { tab, current ->
            val filter = query.change(type = tab)
            val controller = collection.page(filter)
            val window by key(controller) { controller.state.collectAsState() }
            val retry = { collection.load(scope, filter, refresh = true) }
            val more = { collection.load(scope, filter, more = true) }
            val feed = FeedPage(window.asPage(current), retry, more, window.refreshing)
            RefreshHapticEffect(window.refreshing)
            PullToRefreshBox(window.refreshing, retry, Modifier.fillMaxSize()) {
                BookmarkResults(
                    filter, feed, { collection.work(it).id }, active.takeIf { current },
                    { collection.select(query.copy(tag = null)) }, visible, grid, list,
                ) { item, rows, modifier, checked, toggle ->
                    val work = collection.work(item)
                    card(item, rows, modifier, checked, toggle, {
                        if (work.isNovel) openNovel(work.id) else openIllust(work.id)
                    }) { enabled ->
                        collection.toggle(scope, item, enabled, removed, failed)
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarkScaffold(
    detail: WorkDetailState,
    selecting: Boolean,
    hasVisible: Boolean,
    onSelectionChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    notifications: @Composable (Modifier) -> Unit,
    detailPane: @Composable (WorkDetailTarget) -> Unit,
    content: @Composable ColumnScope.(openIllust: (Long) -> Unit, openNovel: (Long) -> Unit) -> Unit,
) {
    BackHandler(enabled = selecting) { onSelectionChange(false) }
    Scaffold(
        topBar = {
            BookmarkTopBar(
                onBack = detailPaneBackAction(detail.selected) {
                    if (selecting) onSelectionChange(false) else onBack()
                },
                hasVisible = hasVisible,
                selectionMode = selecting,
                onToggle = {
                    if (!selecting) detail.close()
                    onSelectionChange(!selecting)
                },
            )
        },
        snackbarHost = { notifications(Modifier.navigationBarsPadding()) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        WorkDetailOverlay(
            state = detail,
            onOpenIllust = onOpenIllust,
            onOpenNovel = onOpenNovel,
            detailPane = detailPane,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        ) { openIllust, openNovel ->
            Column(Modifier.fillMaxSize()) { content(openIllust, openNovel) }
        }
    }
}

@Composable
fun ColumnScope.BookmarkPages(
    query: BookmarkQuery,
    onSelect: (BookmarkQuery) -> Unit,
    selecting: Boolean,
    loadTags: suspend (Boolean, Boolean) -> List<String>,
    revision: Int,
    showFilters: Boolean = true,
    selectionBar: @Composable (List<String>) -> Unit,
    content: @Composable (tab: BookmarkType, current: Boolean) -> Unit,
) {
    var directory by remember(query.type, query.restrict, showFilters) { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(query.type, query.restrict, revision, showFilters) {
        if (showFilters) optional { loadTags(query.novel, query.privateOnly) }?.let { directory = it }
    }
    BookmarkPages(
        type = query.type, onSelectType = { onSelect(query.change(type = it)) },
        restrict = query.restrict, onSelectRestrict = { onSelect(query.change(restrict = it)) },
        selectedTag = query.tag, onSelectTag = { onSelect(query.copy(tag = it)) },
        tags = directory, showFilters = showFilters, selecting = selecting,
        selectionBar = { selectionBar(directory) }, content = content,
    )
}

@Composable
fun ColumnScope.BookmarkPages(
    type: BookmarkType,
    onSelectType: (BookmarkType) -> Unit,
    selecting: Boolean,
    restrict: BookmarkRestrict,
    onSelectRestrict: (BookmarkRestrict) -> Unit,
    tags: List<String?>,
    selectedTag: String?,
    onSelectTag: (String?) -> Unit,
    showFilters: Boolean = true,
    selectionBar: @Composable () -> Unit = {},
    content: @Composable (tab: BookmarkType, current: Boolean) -> Unit,
) {
    val pager = rememberPagerState(initialPage = type.ordinal) { BookmarkType.entries.size }
    LaunchedEffect(pager.currentPage) { onSelectType(BookmarkType.entries[pager.currentPage]) }
    FeedPager(pager, userScrollEnabled = !selecting, header = { select ->
        if (showFilters) {
            AnimatedContent(
                targetState = selecting,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "bookmarkHeaderMode",
            ) { active ->
                if (active) selectionBar()
                else BookmarkFilterHeader(
                    selectedPage = pager.currentPage,
                    onSelectPage = select,
                    restrict = restrict,
                    onSelectRestrict = onSelectRestrict,
                    tags = tags,
                    selectedTag = selectedTag,
                    onSelectTag = onSelectTag,
                )
            }
        }
    }) { index, current ->
        val tab = BookmarkType.entries[index]
        // 相邻页会提前组合，只允许已切换完成的当前数据源续页或进入多选。
        content(tab, current && tab == type)
    }
}

@Composable
fun RemoveBookmarksDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(Res.string.bookmark_batch_remove_title),
        message = stringResource(Res.string.bookmark_batch_remove_message, count),
        confirmText = stringResource(Res.string.bookmark_batch_remove_confirm),
        variant = ConfirmDialogVariant.DANGER,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
private fun <T> BookmarkResults(
    query: BookmarkQuery,
    page: FeedPage<T>,
    idOf: (T) -> Long,
    selection: PageSelection<Long>?,
    clearTag: () -> Unit,
    visible: ((T) -> Boolean)? = null,
    grid: LazyStaggeredGridState? = null,
    list: LazyListState? = null,
    card: ResultCard<T>,
) {
    val tagged = query.tag != null
    PagedFeedLayout(
        state = page.state, onRetry = page.retry,
        emptyText = stringResource(if (tagged) Res.string.bookmark_tag_empty else Res.string.bookmark_empty),
        emptyActionLabel = if (tagged) stringResource(Res.string.bookmark_clear_tag) else null,
        onEmptyAction = clearTag.takeIf { tagged },
    ) { content ->
        SelectableResults(content, !query.novel, query.novel, true, idOf, selection, visible, grid, list, grid != null, page.more, card)
    }
}
