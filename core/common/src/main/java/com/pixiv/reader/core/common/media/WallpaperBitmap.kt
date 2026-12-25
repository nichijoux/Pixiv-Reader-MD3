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
    val maxPixels = maxOf(12_000_000L, width.toLong() * height)
    var sample = 1
    while (sample <= minOf(bounds.outWidth, bounds.outHeight) / 2) {
        val next = sample * 2
        val coversTarget = bounds.outWidth / next >= width && bounds.outHeight / next >= height
        val exceedsBudget = (bounds.outWidth / sample).toLong() * (bounds.outHeight / sample) > maxPixels
        if (!coversTarget && !exceedsBudget) break
        sample = next
    }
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
