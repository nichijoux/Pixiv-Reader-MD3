package com.pixiv.reader.app

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import coil.ImageLoader
import coil.disk.DiskCache
import coil.intercept.Interceptor
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.request.ImageResult
import coil.request.SuccessResult
import coil.size.Size
import com.pixiv.api.network.ImageInterceptor
import com.pixiv.reader.core.common.media.ImageRequests
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageCacheDeviceTest {
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    @Test fun lateCoilResultIsClearedAndTheNextLoadKeepsItsSizeAndImageHeaders() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val out = ByteArrayOutputStream()
        val pixels = Bitmap.createBitmap(49, 35, Bitmap.Config.ARGB_8888)
        try {
            check(pixels.compress(Bitmap.CompressFormat.PNG, 100, out))
        } finally {
            pixels.recycle()
        }
        val calls = AtomicInteger()
        val client = OkHttpClient.Builder()
            .addInterceptor(ImageInterceptor("mirror.example.org"))
            .addInterceptor { chain ->
                val request = chain.request()
                check(request.url.host == "mirror.example.org")
                check(request.header("Referer") == "https://app-api.pixiv.net/")
                check(request.header("Authorization") == null && request.header("Cookie") == null)
                calls.incrementAndGet()
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").header("Content-Type", "image/png")
                    .body(out.toByteArray().toResponseBody()).build()
            }.build()
        val requests = ImageRequests()
        val ready = CompletableDeferred<Unit>()
        val exited = CompletableDeferred<Unit>()
        val directory = File(context.cacheDir, "images-${System.nanoTime()}")
        val disk = DiskCache.Builder().directory(directory).maxSizeBytes(2L shl 20).build()
        val memory = MemoryCache.Builder(context).maxSizeBytes(2 shl 20).build()
        val loader = ImageLoader.Builder(context)
            .callFactory(client).memoryCache(memory).diskCache(disk).respectCacheHeaders(false)
            .components {
                add(PixivImageInterceptor(requests) { 1 })
                add(object : Interceptor {
                    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                        val result = chain.proceed(chain.request)
                        if (ready.complete(Unit)) {
                            try {
                                awaitCancellation()
                            } finally {
                                exited.complete(Unit)
                            }
                        }
                        return result
                    }
                })
            }.build()
        val url = "https://i.pximg.net/img-master/7.png"
        suspend fun load(source: String): ImageResult = loader.execute(
            ImageRequest.Builder(context).data(source).size(Size.ORIGINAL).build(),
        )
        try {
            val old = async(Dispatchers.Default) { runCatching { load(url) }.getOrNull() }
            withTimeout(10_000) { ready.await() }
            withTimeout(10_000) {
                requests.clear {
                    assertTrue(exited.isCompleted)
                    disk.clear()
                    memory.clear()
                }
            }
            assertFalse(old.await() is SuccessResult)
            assertEquals(0L, disk.size)
            assertEquals(0, memory.size)
            repeat(2) {
                val next = load(url) as SuccessResult
                assertEquals(49, next.drawable.intrinsicWidth)
                assertEquals(35, next.drawable.intrinsicHeight)
            }
            assertEquals(2, calls.get())
            repeat(2) {
                val signed = load("$url?signature=sample") as SuccessResult
                assertNull(signed.memoryCacheKey)
            }
            assertEquals(4, calls.get())
        } finally {
            loader.shutdown()
            disk.clear()
            directory.deleteRecursively()
        }
    }
}
