package com.pixiv.reader.feature.notification

expect fun notificationNow(): Long
expect fun notificationMillis(iso: String?): Long?
expect fun notificationDate(epochMillis: Long): String
