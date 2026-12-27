package com.pixiv.reader.app

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import com.pixiv.reader.core.ui.component.card.CardAuthor
import com.pixiv.reader.core.ui.component.detail.IllustInfoLayout
import com.pixiv.reader.core.ui.component.detail.defaultIllustDetailStrings
import com.pixiv.reader.feature.novel.ui.NovelHeaderLayout
import com.pixiv.reader.feature.novel.ui.NovelSeriesHeaderLayout

/** 三个平台共用的离线输入，所有图像均取自项目内置的外观预览。 */
internal object TabletSceneData {
    const val WIDTH = 1280
    const val HEIGHT = 800
    const val AUTHOR = "Sora"
    const val CAPTION = "风吹过的夜晚"
    const val AUTHOR_ID = 123L
    const val ART_WIDTH = 600
    val topics = listOf("蓝色", "星空", "夏日", "花", "海")
    val tags = listOf("夜空", "海边")
    val entries = List(36) { index ->
        Entry(
            id = index + 1L,
            title = "星空与海 · ${index + 1}",
            height = 420 + index % 4 * 120,
            night = index % 3 == 1 || index % 5 == 3,
            pages = if (index == 0) 2 else 1,
        )
    }

    data class Entry(val id: Long, val title: String, val height: Int, val night: Boolean, val pages: Int)
}

@Composable
internal fun AuthorHeaders(author: String, event: (String) -> Unit) {
    Column {
        NovelHeaderLayout(
            id = 1L, title = "Book", publishDate = "2026-01-01",
            authorId = 7L, authorName = author, avatar = null, onOpenUser = { event("user:$it") },
            words = "42", favorites = "3", views = "8", allTags = emptyList(),
            isAuthorFollowed = false, isAuthorFollowing = false,
            onToggleFollowAuthor = { event("follow") }, onSearchTag = {}, caption = {},
        )
        NovelSeriesHeaderLayout(
            title = "Series", parts = 2, concluded = false, totalWords = null,
            author = CardAuthor("Bob", null), onOpenAuthor = { event("series") },
            onToggleFollowAuthor = { event("follow") }, caption = {}, coverUrl = null, onOpenCover = {},
        )
        IllustInfoLayout(
            illustId = 3L, title = "Art", authorId = 8L, authorName = "Cora", avatarUrl = null,
            views = "12", bookmarks = "6", pageCount = 1, allTags = emptyList(),
            strings = defaultIllustDetailStrings(), onOpenUser = { event("user:$it") }, onSearchTag = {},
            isAuthorFollowed = false, isAuthorFollowing = false, onToggleFollowAuthor = { event("follow") },
            paneActions = emptyList(), caption = {},
        )
    }
}
