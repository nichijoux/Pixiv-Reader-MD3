package com.pixiv.reader.app

import android.app.WallpaperManager
import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.core.common.media.setWallpaperFromFile
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WallpaperDeviceTest {
    @Test fun expiredOwnerCannotApplyAnAlreadyDecodedImage() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("wallpaper-test-", ".png", context.cacheDir)
        try {
            val image = Bitmap.createBitmap(128, 256, Bitmap.Config.ARGB_8888)
            try {
                file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                image.recycle()
            }
            val manager = WallpaperManager.getInstance(context)
            val supported = manager.isWallpaperSupported && manager.isSetWallpaperAllowed
            var checked = 0
            assertFalse(setWallpaperFromFile(context, file) {
                checked++
                false
            })
            assertEquals(if (supported) 1 else 0, checked)
        } finally {
            file.delete()
        }
    }
}
