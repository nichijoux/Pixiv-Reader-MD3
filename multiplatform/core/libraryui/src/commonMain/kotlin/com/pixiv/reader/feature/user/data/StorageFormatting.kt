package com.pixiv.reader.feature.user.data

import com.pixiv.reader.core.common.format.formatFileSize

fun storageSize(bytes: Long): String = if (bytes < 1024) "$bytes B" else formatFileSize(bytes)
