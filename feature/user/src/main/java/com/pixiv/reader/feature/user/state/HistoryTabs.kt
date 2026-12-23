package com.pixiv.reader.feature.user.state

import androidx.annotation.StringRes
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.feature.user.R as UserR

/** 历史类型筛选（作品 / 小说 / 用户；作品段涵盖插画/漫画/动图）。 */
enum class HistoryFilter(val targetType: String, @param:StringRes val labelRes: UiStringId) {
    ILLUST("illust", UserR.string.user_label_works),
    NOVEL("novel", UserR.string.user_label_novels),
    USER("user", UserR.string.history_filter_user),
}
