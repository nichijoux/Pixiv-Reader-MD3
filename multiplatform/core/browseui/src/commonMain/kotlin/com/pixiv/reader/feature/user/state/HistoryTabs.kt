package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.common.model.StoredCategory
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.shared.resources.*

/** 历史类型筛选（作品 / 小说 / 用户；作品段涵盖插画/漫画/动图）。 */
enum class HistoryFilter(val targetType: String, val labelRes: UiStringId) {
    ILLUST(StoredCategory.ILLUST.type, Res.string.user_label_works),
    NOVEL(StoredCategory.NOVEL.type, Res.string.user_label_novels),
    USER(StoredCategory.USER.type, Res.string.history_filter_user),
}
