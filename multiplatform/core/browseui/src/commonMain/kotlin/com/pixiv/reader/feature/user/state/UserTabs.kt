package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.shared.resources.*

enum class UserSection(val labelRes: UiStringId) {
    ILLUST(Res.string.user_label_illustrations),
    MANGA(Res.string.user_label_manga),
    NOVEL(Res.string.user_label_novels),
    SERIES(Res.string.user_section_series),
    RELATED(Res.string.user_tab_related),
}
