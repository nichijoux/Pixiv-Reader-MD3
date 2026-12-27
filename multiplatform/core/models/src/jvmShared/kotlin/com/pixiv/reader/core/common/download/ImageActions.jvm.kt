package com.pixiv.reader.core.common.download

// 大图解码可能耗尽位图内存，保留失败提示，其他 JVM 错误继续抛出。
internal actual fun Throwable.isWallpaperFailure() = this is Exception || this is OutOfMemoryError
