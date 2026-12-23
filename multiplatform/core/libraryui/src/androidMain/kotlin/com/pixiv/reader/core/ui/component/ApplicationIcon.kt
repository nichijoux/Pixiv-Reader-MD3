package com.pixiv.reader.core.ui.component

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext

// 登录和关于页共用宿主真实的启动器图标，不依赖 app 模块的资源 ID。
@Composable
fun rememberApplicationIcon(): Painter? {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            val icon = context.packageManager.getApplicationIcon(context.packageName)
            val bitmap = if (icon is BitmapDrawable) icon.bitmap else {
                val size = maxOf(icon.intrinsicWidth, icon.intrinsicHeight).coerceAtLeast(1)
                Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
                    icon.setBounds(0, 0, size, size)
                    icon.draw(Canvas(it))
                }
            }
            BitmapPainter(bitmap.asImageBitmap())
        }.getOrNull()
    }
}
