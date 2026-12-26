package com.pixiv.reader.feature.bookmark

import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.Query
import com.pixiv.reader.core.interaction.BatchOperation
import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.shared.resources.*

enum class BookmarkType(val labelRes: UiStringId) {
    ILLUST(Res.string.bookmark_type_illust),
    NOVEL(Res.string.bookmark_type_novel),
}

enum class BookmarkRestrict(val apiValue: String, val labelRes: UiStringId) {
    PUBLIC("public", Res.string.bookmark_restrict_public),
    PRIVATE("private", Res.string.bookmark_restrict_private),
}

data class BookmarkQuery(
    val type: BookmarkType,
    val restrict: BookmarkRestrict = BookmarkRestrict.PUBLIC,
    val tag: String? = null,
) {
    val novel get() = type == BookmarkType.NOVEL
    val privateOnly get() = restrict == BookmarkRestrict.PRIVATE

    fun feed(base: Query) = base.copy(
        feed = if (novel) Feed.BOOKMARK_NOVELS else Feed.BOOKMARKS,
        text = tag.orEmpty(), privateOnly = privateOnly,
    )

    fun change(type: BookmarkType = this.type, restrict: BookmarkRestrict = this.restrict) =
        if (type == this.type && restrict == this.restrict) this else BookmarkQuery(type, restrict)

    // 只移出已确认且不再匹配当前目录的项。部分失败时保持后续页的重试目标。
    fun <K> reconcile(action: BatchOperation, draft: BookmarkDraft, succeeded: Set<K>, remove: (K) -> Unit) {
        if (action == BatchOperation.REMOVE || action == BatchOperation.EDIT &&
            (privateOnly != draft.privateOnly || tag != null && tag !in draft.tags)
        ) succeeded.forEach(remove)
    }
}
