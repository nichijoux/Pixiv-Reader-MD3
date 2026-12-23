package com.pixiv.reader.feature.bookmark

import androidx.annotation.StringRes
import com.pixiv.reader.core.ui.R as UiR
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.feature.bookmark.R as BookmarkR

enum class BookmarkType(@param:StringRes val labelRes: UiStringId) {
    ILLUST(BookmarkR.string.bookmark_type_illust),
    NOVEL(BookmarkR.string.bookmark_type_novel),
}

enum class BookmarkRestrict(val apiValue: String, @param:StringRes val labelRes: UiStringId) {
    PUBLIC("public", UiR.string.bookmark_restrict_public),
    PRIVATE("private", UiR.string.bookmark_restrict_private),
}
