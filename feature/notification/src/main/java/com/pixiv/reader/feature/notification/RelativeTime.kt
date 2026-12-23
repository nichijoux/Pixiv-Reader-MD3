package com.pixiv.reader.feature.notification

import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.feature.notification.R as NotificationR

/** [Res] 走 stringResource 格式化，[Date] 为直接展示的日期文本。 */
sealed interface RelativeTime {
    data class Res(val resId: UiStringId, val arg: Long = 0L) : RelativeTime

    /** 超过一周：直接显示本地时区的 yyyy-MM-dd。 */
    data class Date(val text: String) : RelativeTime
}

/**
 * 通知时间（ISO 8601）转相对时间。解析失败或时间在未来（时钟偏差）返回 null，UI 不显示时间。
 */
fun relativeTime(iso: String?, nowMs: Long): RelativeTime? {
    val t = notificationMillis(iso) ?: return null
    val diffMin = (nowMs - t) / 60_000
    return when {
        diffMin < 0 -> null
        diffMin < 1 -> RelativeTime.Res(NotificationR.string.notification_time_just_now)
        diffMin < 60 -> RelativeTime.Res(NotificationR.string.notification_time_minutes_ago, diffMin)
        diffMin < 60 * 24 -> RelativeTime.Res(NotificationR.string.notification_time_hours_ago, diffMin / 60)
        diffMin < 60L * 24 * 7 -> RelativeTime.Res(NotificationR.string.notification_time_days_ago, diffMin / (60L * 24))
        else -> RelativeTime.Date(notificationDate(t))
    }
}
