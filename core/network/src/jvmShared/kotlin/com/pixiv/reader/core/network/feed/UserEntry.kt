package com.pixiv.reader.core.network.feed

import com.pixiv.reader.shared.WorkEntry
import com.pixiv.api.model.Illust
import com.pixiv.reader.shared.Work

class UserEntry(
    override val work: Work,
    val image: Illust?,
    override val confirmedBookmark: Boolean? = work.bookmarked,
) : WorkEntry
