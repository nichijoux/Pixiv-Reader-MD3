package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.*
import com.pixiv.reader.feature.bookmark.BookmarkPages
import com.pixiv.reader.feature.bookmark.BookmarkRestrict
import com.pixiv.reader.feature.bookmark.BookmarkType
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException

@Composable
internal fun ColumnScope.BookmarkPager(
    state: BrowseState,
    open: (Work) -> Unit,
    exitSelection: (() -> Unit)?,
    own: Boolean,
) {
    val app = LocalApp.current
    val q = state.query
    val novel = q.feed == Feed.BOOKMARK_NOVELS
    var tags by remember(novel, q.privateOnly) { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(novel, q.privateOnly, own) {
        if (!own) return@LaunchedEffect
        try {
            tags = app.catalog.bookmarkTags(novel, q.privateOnly)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // 标签列表异常时仍保留所有收藏。
        }
    }
    fun feed(tab: BookmarkType) = if (tab == BookmarkType.NOVEL) Feed.BOOKMARK_NOVELS else Feed.BOOKMARKS
    val results = state.results(q)
    val selection = rememberWorkSelection(exitSelection != null, q, results)
    BookmarkPages(
        type = if (novel) BookmarkType.NOVEL else BookmarkType.ILLUST,
        onSelectType = { tab ->
            if (q.feed != feed(tab)) state.choose(q.copy(feed = feed(tab), text = ""))
        },
        selecting = exitSelection != null,
        showFilters = own,
        selectionBar = {
            if (selection != null && exitSelection != null) {
                BatchControls(q, selection, exitSelection) { results.refresh++ }
            }
        },
        restrict = if (q.privateOnly) BookmarkRestrict.PRIVATE else BookmarkRestrict.PUBLIC,
        onSelectRestrict = { choice ->
            val restricted = choice == BookmarkRestrict.PRIVATE
            if (restricted != q.privateOnly) state.choose(q.copy(privateOnly = restricted, text = ""))
        },
        tags = tags,
        selectedTag = q.text.ifBlank { null },
        onSelectTag = { state.choose(q.copy(text = it.orEmpty())) },
    ) { tab, current ->
        val query = if (feed(tab) == q.feed) q else q.copy(feed = feed(tab), text = "")
        FeedList(query, state.results(query), state.selection, open,
            empty = if (query.text.isBlank()) Res.string.bookmark_empty else Res.string.bookmark_tag_empty,
            selection = selection.takeIf { current }, currentPage = current)
    }
}
