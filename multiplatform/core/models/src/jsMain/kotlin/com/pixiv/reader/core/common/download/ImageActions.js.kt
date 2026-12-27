package com.pixiv.reader.core.common.download

internal actual fun Throwable.isWallpaperFailure() = this is Exception
