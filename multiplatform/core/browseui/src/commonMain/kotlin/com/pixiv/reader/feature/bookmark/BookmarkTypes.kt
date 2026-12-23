package com.pixiv.reader.feature.bookmark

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
