package com.pixiv.reader.core.ui.component.list

// 两个 JVM 宿主沿用 Android 的 java.time 实现，其余平台需提供本地日历边界。
expect fun parseDatePickerMillis(date: String): Long?
expect fun formatDatePickerMillis(millis: Long): String
expect fun yesterdayPickerMillis(): Long
