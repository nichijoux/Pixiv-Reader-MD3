package com.pixiv.reader.feature.follow.data

import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.sortedUsers
import java.text.Collator
import java.util.Locale

/**
 * 纯函数，JVM 单测覆盖。排序在已加载数据上做（零额外请求）；「关注时间」模式只能保持 API 顺序
 * （v1/user/following 官方序即关注时间倒序，模型无关注时间字段无法本地重排）。
 */
object FollowUserSorter {

    /**
     * zh 拼音 + 英文混合排序（Collator 拼音规则，JVM 标准库故纯 JVM 可测）。
     * 强度 PRIMARY 表忽略大小写与变音符。
     */
    private val nameCollator: Collator =
        Collator.getInstance(Locale.CHINA).apply { strength = Collator.PRIMARY }

    fun sort(users: List<UserPreview>, mode: FollowSortMode) = mode.sortedUsers(
        users,
        name = { it.user?.name.orEmpty() },
        latest = { it.illusts.firstOrNull()?.create_date },
        compareNames = nameCollator::compare,
    )
}
