package com.pixiv.reader.feature.user.state

import androidx.annotation.StringRes
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.feature.user.R as UserR

enum class UserSection(@param:StringRes val labelRes: UiStringId) {
    ILLUST(UserR.string.user_label_illustrations),
    MANGA(UserR.string.user_label_manga),
    NOVEL(UserR.string.user_label_novels),
    SERIES(UserR.string.user_section_series),
    RELATED(UserR.string.user_tab_related),
}
