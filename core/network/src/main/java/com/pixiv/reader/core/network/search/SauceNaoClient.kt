package com.pixiv.reader.core.network.search

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

@Singleton
class SauceNaoClient @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }

    suspend fun searchByUri(
        imageUri: Uri,
        apiKey: String? = null,
    ): SourceResults = withContext(Dispatchers.IO) {
        val jpeg = compressImageForUpload(imageUri) ?: throw SourceSearchException(SourceSearchException.EMPTY_IMAGE)
        currentCoroutineContext().ensureActive()
        httpClient.searchSources(jpeg, apiKey.orEmpty(), USER_AGENT)
    }

    /** 按最长边 1024px 二次幂降采样并转 JPEG，兼顾搜图准确率与上传速度。 */
    private fun compressImageForUpload(uri: Uri): ByteArray? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val input = resolver.openInputStream(uri) ?: return null
        input.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        var longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / 2 >= MAX_UPLOAD_EDGE) {
            sample *= 2
            longest /= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            ?: return null
        return try {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            out.toByteArray().takeIf { it.isNotEmpty() }
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        private const val USER_AGENT = "PixivReader-Android/1.0"
        private const val MAX_UPLOAD_EDGE = 1024
        private const val JPEG_QUALITY = 85
    }
}
