package com.pixiv.reader.core.network.feed

import com.pixiv.api.model.Illust
import com.pixiv.reader.shared.Work

// 列表和本地记录共用作品投影，保留原插画用于横滑、快照和下载。
class UserEntry(
    val work: Work,
    val image: Illust?,
    val confirmedBookmark: Boolean? = work.bookmarked,
)
