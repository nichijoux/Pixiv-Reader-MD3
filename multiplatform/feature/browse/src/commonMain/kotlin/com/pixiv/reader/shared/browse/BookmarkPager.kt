package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.feature.bookmark.BookmarkFilterHeader
import com.pixiv.reader.feature.bookmark.BookmarkRestrict
import com.pixiv.reader.feature.bookmark.BookmarkType
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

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
    val pager = rememberPagerState(initialPage = if (novel) 1 else 0) { BookmarkType.entries.size }
    val scope = rememberCoroutineScope()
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
    fun feed(index: Int) = if (BookmarkType.entries[index] == BookmarkType.NOVEL) Feed.BOOKMARK_NOVELS else Feed.BOOKMARKS
    LaunchedEffect(pager.currentPage) {
        if (q.feed != feed(pager.currentPage)) state.choose(q.copy(feed = feed(pager.currentPage), text = ""))
    }
    if (exitSelection == null && own) {
        BookmarkFilterHeader(
            selectedPage = pager.currentPage,
            onSelectPage = { scope.launch { pager.animateScrollToPage(it) } },
            restrict = if (q.privateOnly) BookmarkRestrict.PRIVATE else BookmarkRestrict.PUBLIC,
            onSelectRestrict = { choice ->
                val restricted = choice == BookmarkRestrict.PRIVATE
                if (restricted != q.privateOnly) state.choose(q.copy(privateOnly = restricted, text = ""))
            },
            tags = tags,
            selectedTag = q.text.ifBlank { null },
            onSelectTag = { state.choose(q.copy(text = it.orEmpty())) },
        )
    }
    HorizontalPager(pager, Modifier.weight(1f), userScrollEnabled = exitSelection == null) { page ->
        val query = if (feed(page) == q.feed) q else q.copy(feed = feed(page), text = "")
        FeedList(query, state.results(query), state.selection, open,
            empty = if (query.text.isBlank()) Res.string.bookmark_empty else Res.string.bookmark_tag_empty,
            exitSelection = exitSelection.takeIf { page == pager.currentPage })
    }
}
