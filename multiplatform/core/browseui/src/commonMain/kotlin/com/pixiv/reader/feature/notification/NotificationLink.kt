package com.pixiv.reader.feature.notification

import com.pixiv.reader.core.network.model.InboxItem

/**
 * 每条通知只有 target_url 一个跳转目标，整行 / 头像 / 缩略图共用
 *（数据层无独立 userId/workId 字段，无法按区域拆分）。
 */
sealed interface NotificationTarget {
    /** 用户主页。 */
    data class User(val userId: Long) : NotificationTarget

    /** 插画详情。 */
    data class Illust(val illustId: Long) : NotificationTarget

    /** 小说详情。 */
    data class Novel(val novelId: Long) : NotificationTarget

    data object Unknown : NotificationTarget
}

/**
 * 兼容官方复数形式（pixiv://users/123）与应用内单数深链形式，带查询参数亦可。
 */
fun parseNotificationTarget(url: String?): NotificationTarget {
    if (url.isNullOrBlank()) return NotificationTarget.Unknown
    if (!url.startsWith("pixiv://", ignoreCase = true)) return NotificationTarget.Unknown
    val body = url.substring("pixiv://".length).substringBefore('?').substringBefore('#')
    val parts = body.removeSuffix("/").split('/')
    if (parts.size != 2 || parts[1].any { it !in '0'..'9' }) return NotificationTarget.Unknown
    val kind = parts[0].lowercase().removeSuffix("s")
    val id = parts[1].toLongOrNull()?.takeIf { it > 0L } ?: return NotificationTarget.Unknown
    return when (kind) {
        "user" -> NotificationTarget.User(id)
        "illust" -> NotificationTarget.Illust(id)
        "novel" -> NotificationTarget.Novel(id)
        else -> NotificationTarget.Unknown
    }
}

fun InboxItem.openNotificationLink(
    onOpenGroup: ((Long, String?) -> Unit)?,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
): Boolean {
    if (id <= 0) return false
    // 普通通知也可能带分组信息，子列表只解析目标，不递归压入相同分组。
    if (onOpenGroup != null && groupUnread != null) {
        onOpenGroup(id, groupTitle)
        return true
    }
    return when (val target = parseNotificationTarget(this.target)) {
        is NotificationTarget.User -> { onOpenUser(target.userId); true }
        is NotificationTarget.Illust -> { onOpenIllust(target.illustId); true }
        is NotificationTarget.Novel -> { onOpenNovel(target.novelId); true }
        NotificationTarget.Unknown -> false
    }
}
