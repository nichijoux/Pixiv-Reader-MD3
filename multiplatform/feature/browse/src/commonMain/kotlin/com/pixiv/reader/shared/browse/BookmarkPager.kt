package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.interaction.WorkBatch
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.feature.bookmark.BookmarkCollection
import com.pixiv.reader.feature.bookmark.BookmarkScreen
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import com.pixiv.reader.feature.bookmark.BookmarkQuery
import androidx.compose.runtime.*
import com.pixiv.reader.feature.bookmark.BookmarkRestrict
import com.pixiv.reader.feature.bookmark.BookmarkType
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp

private fun BookmarkQuery.feed(base: Query) = base.copy(
    feed = if (novel) Feed.BOOKMARK_NOVELS else Feed.BOOKMARKS, text = tag.orEmpty(), privateOnly = privateOnly,
)

@Composable
internal fun BookmarkPager(state: BrowseState) {
    val app = LocalApp.current
    val q = state.query
    val account by app.accounts.state.collectAsState()
    val prefs by app.library.preferences.collectAsState()
    val rules = remember(prefs) { prefs.feedFilter(q) }
    val source = Triple(app.catalog, account.generation to account.connectionVersion, rules)
    val collection = remember(state, source) {
        state.bookmarks?.takeIf { state.bookmarkSource == source } ?: BookmarkCollection<Work>(
            initial = BookmarkQuery(
                if (q.feed == Feed.BOOKMARK_NOVELS) BookmarkType.NOVEL else BookmarkType.ILLUST,
                if (q.privateOnly) BookmarkRestrict.PRIVATE else BookmarkRestrict.PUBLIC,
                q.text.ifBlank { null },
            ),
            work = { it }, version = app::interactionVersion,
            fetch = { query, cursor ->
                val page = app.catalog.fetch(query.feed(q), cursor)
                PageBatch(page.items, page.cursor)
            },
            save = { item, enabled, draft -> app.saveBookmark(item, enabled, draft.privateOnly, draft.tags) },
            accepts = { rules.accepts(q, it) },
        ).also { state.bookmarks = it; state.bookmarkSource = source }
    }
    val filter by key(collection) { collection.query.collectAsState() }
    LaunchedEffect(filter) { state.choose(filter.feed(q)) }
    val scope = rememberCoroutineScope()
    val batch = remember(collection) { WorkBatch(scope, app::interactionVersion) }
    DisposableEffect(batch) { onDispose { batch.cancel() } }
    val notices = LocalNotificationHostState.current
    val removed = stringResource(Res.string.core_msg_unbookmarked)
    val undo = stringResource(Res.string.action_undo)
    val menu = remember(collection) { WorkMenu() }
    WorkMenuHost(menu)
    key(collection) {
        BookmarkScreen(
            collection, scope, batch, app.back,
            onOpen = { app.navigate(Destination.Detail(it)) },
            loadTags = app.catalog::bookmarkTags,
            removed = { notices?.show(removed, NotificationType.Info, undo, it) },
            failed = { app.failure(it) },
            report = { _, result ->
                app.message(if (result.failed.isEmpty()) Res.string.desktop_batch_done else Res.string.desktop_batch_remaining)
            },
            showFilters = account.active != null && (q.id == 0L || q.id == account.active?.uid),
            download = { app.enqueueSelection(it) }, downloadHint = downloadHint(filter.novel),
            grid = state.results(filter.change(type = BookmarkType.ILLUST).feed(q)).grid,
            list = state.results(filter.change(type = BookmarkType.NOVEL).feed(q)).list,
            detailPane = { _, seed, close ->
                if (seed != null) {
                    var current by remember(seed.key) { mutableStateOf(seed) }
                    WorkDetail(current, close = close, onRelated = { current = it })
                }
            },
        ) { row, _, modifier, checked, toggle, open, favorite ->
            WorkCard(row, menu, prefs.compact, row.blockKey in prefs.blockedWorks, checked, toggle != null,
                null, false, { (toggle ?: open).invoke() }, modifier, onFavorite = favorite)
        }
    }
}
