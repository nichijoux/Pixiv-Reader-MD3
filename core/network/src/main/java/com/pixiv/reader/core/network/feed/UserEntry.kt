package com.pixiv.reader.core.network.feed

import com.pixiv.api.model.Illust
import com.pixiv.reader.shared.Work

// 原生横滑、快照和下载仍需插画源对象，用户及小说只使用规范化卡片。
class UserEntry(
    val work: Work,
    val image: Illust?,
    val confirmedBookmark: Boolean? = work.bookmarked,
)
