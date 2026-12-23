package com.pixiv.reader.feature.user.state

import androidx.annotation.StringRes
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.feature.user.R as UserR

/** 作品段涵盖插画/漫画/动图，小说段含 txt/epub/md/pdf/docx。 */
enum class DownloadFilter(@param:StringRes val labelRes: UiStringId, val types: List<String>) {
    ILLUST(UserR.string.user_label_works, listOf("illust", "ugoira")),
    NOVEL(UserR.string.user_label_novels, listOf("novel")),
}
