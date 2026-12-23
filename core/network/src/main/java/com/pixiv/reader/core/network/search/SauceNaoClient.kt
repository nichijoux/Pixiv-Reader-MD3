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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Singleton
class SauceNaoClient @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    suspend fun searchByUri(
        imageUri: Uri,
        apiKey: String? = null,
    ): Result<SauceNaoSearchResult> = withContext(Dispatchers.IO) {
        try {
            val jpegBytes = compressImageForUpload(imageUri)
                ?: throw SauceNaoApiException(STATUS_EMPTY_IMAGE, "empty_image")

            val bodyBuilder = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("output_type", "2")
                .addFormDataPart("db", "999")
                .addFormDataPart("numres", "12")
                .addFormDataPart(
                    "file",
                    "image.jpg",
                    jpegBytes.toRequestBody("image/jpeg".toMediaType()),
                )
            apiKey?.trim()?.takeIf { it.isNotEmpty() }?.let {
                bodyBuilder.addFormDataPart("api_key", it)
            }

            val request = Request.Builder()
                .url(ENDPOINT)
                .header("User-Agent", USER_AGENT)
                .post(bodyBuilder.build())
                .build()

            httpClient.newCall(request).execute().use { response ->
                val code = response.code
                val text = response.body.string()
                if (code == 429) {
                    throw SauceNaoApiException(STATUS_RATE_LIMITED, text.ifBlank { "rate_limited" })
                }
                if (code == 403) {
                    throw SauceNaoApiException(STATUS_INVALID_API_KEY, text.ifBlank { "invalid_api_key" })
                }
                if (!response.isSuccessful) {
                    throw SauceNaoApiException(code, text.ifBlank { "HTTP $code" })
                }
                Result.success(SauceNaoParser.parse(text))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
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
        private const val ENDPOINT = "https://saucenao.com/search.php"
        private const val USER_AGENT = "PixivReader-Android/1.0"
        private const val MAX_UPLOAD_EDGE = 1024
        private const val JPEG_QUALITY = 85

        const val STATUS_RATE_LIMITED = 429
        const val STATUS_INVALID_API_KEY = 403
        const val STATUS_EMPTY_IMAGE = -100
    }
}
