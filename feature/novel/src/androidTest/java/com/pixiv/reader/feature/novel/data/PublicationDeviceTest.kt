package com.pixiv.reader.feature.novel.data

import android.content.ContentValues
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.download.IllustDownloadConfig
import com.pixiv.reader.core.download.IllustGalleryExporter
import com.pixiv.reader.core.download.writePublicationReceipt
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class PublicationDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver

    private fun isolatedDirectory(): File {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        assumeTrue(Build.MODEL.contains("sdk_gphone") || Build.FINGERPRINT.contains("generic"))
        return File(context.cacheDir, "test_${System.nanoTime()}").apply { check(mkdir()) }
    }

    private fun assertPublished(uri: Uri, expected: ByteArray) {
        val pending = MediaStore.MediaColumns.IS_PENDING
        resolver.query(uri, arrayOf(pending), null, null, null)!!.use {
            assertTrue(it.moveToFirst())
            assertEquals(0, it.getInt(0))
        }
        assertArrayEquals(expected, resolver.openInputStream(uri)!!.use { it.readBytes() })
    }

    @Test fun galleryRetryKeepsTheSameRowAndFinishesAnInterruptedPublication() = runBlocking {
        val root = isolatedDirectory()
        val page = File(root, "p_1.jpg")
        val marker = File(root, ".p_1.jpg.gallery")
        val created = mutableSetOf<Uri>()
        try {
            val image = Bitmap.createBitmap(20, 24, Bitmap.Config.ARGB_8888)
            try {
                page.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            } finally {
                image.recycle()
            }
            val gallery = IllustGalleryExporter(context)
            suspend fun export(): Uri {
                gallery.exportPage(page, Illust(id = 37, title = root.name), 0, 1, "picture.jpg", IllustDownloadConfig())
                return Uri.parse(marker.readLines()[1]).also { created.add(it) }
            }
            val first = export()
            assertPublished(first, page.readBytes())
            assertEquals(first, export())
            val pending = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "${root.name}_pending.jpg")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }))
            created.add(pending)
            resolver.openOutputStream(pending)!!.use { it.write(page.readBytes()) }
            writePublicationReceipt(marker, marker.readLines().first() + "\n$pending")
            assertEquals(pending, export())
            assertPublished(pending, page.readBytes())
            assertEquals(pending, export())
            assertEquals(2, created.size)
        } finally {
            created.forEach { resolver.delete(it, null, null) }
            page.delete()
            marker.delete()
            root.delete()
        }
    }

    @Test fun exportedBookIsRecoveredBeforeTheIndexIsAcknowledged() = runBlocking {
        val root = isolatedDirectory()
        val marker = File(root, ".committed_path")
        val bytes = "仅用于隔离模拟器".encodeToByteArray()
        val storage = NovelExportStorage(context, UserPreferences(context))
        var created: Uri? = null
        try {
            val path = storage.writeExportFile("${root.name}.txt", "text/plain", bytes, 53, null, marker)
            created = Uri.parse(path)
            assertTrue(path.startsWith("content://media/"))
            assertEquals(path, marker.readText())
            assertPublished(created, bytes)
            repeat(2) { assertEquals(path, storage.readReusableCommittedPath(marker)) }
        } finally {
            created?.let { resolver.delete(it, null, null) }
            marker.delete()
            root.delete()
        }
    }
}
