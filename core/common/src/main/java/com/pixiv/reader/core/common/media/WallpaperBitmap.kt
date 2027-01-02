package com.pixiv.reader.core.common.media

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.annotation.RequiresPermission
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

@RequiresPermission(android.Manifest.permission.SET_WALLPAPER)
suspend fun setWallpaperFromFile(
    context: Context,
    file: File,
    flags: Int? = null,
    valid: suspend () -> Boolean,
): Boolean {
    val manager = WallpaperManager.getInstance(context)
    if (!manager.isWallpaperSupported || !manager.isSetWallpaperAllowed) return false
    currentCoroutineContext().ensureActive()
    // 按系统目标尺寸采样，超长图再用像素预算限制解码分配。
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    check(bounds.outWidth > 0 && bounds.outHeight > 0)
    val metrics = context.resources.displayMetrics
    val width = maxOf(metrics.widthPixels, manager.desiredMinimumWidth, 1)
    val height = maxOf(metrics.heightPixels, manager.desiredMinimumHeight, 1)
    val sample = wallpaperSample(bounds.outWidth, bounds.outHeight, width, height)
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = checkNotNull(BitmapFactory.decodeFile(file.path, options))
    try {
        if (!valid()) return false
        currentCoroutineContext().ensureActive()
        if (flags == null) manager.setBitmap(bitmap) else manager.setBitmap(bitmap, null, true, flags)
        return true
    } finally {
        bitmap.recycle()
    }
}

internal fun wallpaperSample(width: Int, height: Int, targetWidth: Int, targetHeight: Int): Int {
    require(width > 0 && height > 0 && targetWidth > 0 && targetHeight > 0)
    val budget = maxOf(12_000_000L, targetWidth.toLong() * targetHeight)
    var sample = 1
    while (true) {
        // 极窄的长图采样后短边至少有一个像素，不能因短边已到 1 就停止检查长边。
        val pixels = ((width - 1) / sample + 1L) * ((height - 1) / sample + 1L)
        if (pixels <= budget && (width / sample / 2 < targetWidth || height / sample / 2 < targetHeight)) return sample
        sample *= 2
    }
}
