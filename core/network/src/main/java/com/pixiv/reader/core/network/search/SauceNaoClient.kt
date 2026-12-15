package com.pixiv.reader.core.network.search

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.common.parse.PixivUrlParser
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

data class SauceNaoMatch(
    val similarity: Double,
    val thumbnailUrl: String?,
    val indexName: String,
    val title: String?,
    val authorName: String?,
    val pixivId: Long?,
    val memberId: Long?,
    val externalUrls: List<String>,
)

data class SauceNaoSearchResult(
    val matches: List<SauceNaoMatch>,
    val shortRemaining: Int?,
    val longRemaining: Int?,
)

class SauceNaoApiException(
    val status: Int,
    override val message: String,
) : Exception(message)

object SauceNaoParser {

    fun parse(json: String): SauceNaoSearchResult {
        val root = JsonParser.parseString(json).asJsonObject
        val header = root.get("header")?.takeIf { it.isJsonObject }?.asJsonObject
        val status = header?.get("status")?.asIntOrNull() ?: 0
        if (status < 0) {
            val msg = header?.get("message")?.asStringOrNull().orEmpty()
            throw SauceNaoApiException(status, msg)
        }
        val shortRemaining = header?.get("short_remaining")?.asIntOrNull()
        val longRemaining = header?.get("long_remaining")?.asIntOrNull()

        val rawResults = root.get("results")?.takeIf { it.isJsonArray }?.asJsonArray
        val matches = buildList {
            if (rawResults != null) {
                for (elem in rawResults) {
                    if (!elem.isJsonObject) continue
                    parseResultItem(elem.asJsonObject)?.let(::add)
                }
            }
        }.sortedByDescending { it.similarity }

        return SauceNaoSearchResult(
            matches = matches,
            shortRemaining = shortRemaining,
            longRemaining = longRemaining,
        )
    }

    private fun parseResultItem(obj: JsonObject): SauceNaoMatch? {
        val itemHeader = obj.get("header")?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val data = obj.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
        val similarity = itemHeader.get("similarity")?.asDoubleOrNull() ?: return null
        val thumbnail = itemHeader.get("thumbnail")?.asStringOrNull()?.takeIf { it.isNotBlank() }
        val indexName = cleanIndexName(itemHeader.get("index_name")?.asStringOrNull().orEmpty())

        val extUrls = buildList {
            val arr = data.get("ext_urls")
            if (arr != null && arr.isJsonArray) {
                for (u in arr.asJsonArray) {
                    u.asStringOrNull()?.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }

        val directPixivId = data.get("pixiv_id")?.asLongOrNull()?.takeIf { it > 0L }
        val fallbackPixivId = if (directPixivId == null) {
            extUrls.firstNotNullOfOrNull { url ->
                PixivUrlParser.parse(url)?.takeIf { it.type == PixivLinkType.ILLUST }?.id
            }
        } else {
            null
        }
        val memberId = data.get("member_id")?.asLongOrNull()?.takeIf { it > 0L }
            ?: extUrls.firstNotNullOfOrNull { url ->
                PixivUrlParser.parse(url)?.takeIf { it.type == PixivLinkType.USER }?.id
            }

        val title = firstNonBlank(
            data.get("title")?.asStringOrNull(),
            data.get("jp_name")?.asStringOrNull(),
            data.get("eng_name")?.asStringOrNull(),
            data.get("source")?.asStringOrNull(),
            data.get("material")?.asStringOrNull(),
        )
        val author = firstNonBlank(
            data.get("member_name")?.asStringOrNull(),
            data.get("author_name")?.asStringOrNull(),
            data.get("creator")?.asCreatorString(),
        )

        return SauceNaoMatch(
            similarity = similarity,
            thumbnailUrl = thumbnail,
            indexName = indexName,
            title = title,
            authorName = author,
            pixivId = directPixivId ?: fallbackPixivId,
            memberId = memberId,
            externalUrls = extUrls,
        )
    }

    /** SauceNAO index_name 形如 "Index #5: Pixiv Images - 12345_p0.jpg"，仅保留可读来源名。 */
    internal fun cleanIndexName(raw: String): String {
        val afterColon = raw.substringAfter(":", raw).trim()
        return afterColon.substringBefore(" - ").trim().ifBlank { raw.trim() }
    }

    private fun firstNonBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() }?.trim()

    private fun JsonElement.asStringOrNull(): String? =
        if (isJsonPrimitive) runCatching { asString }.getOrNull() else null

    private fun JsonElement.asIntOrNull(): Int? =
        if (isJsonPrimitive) runCatching { asInt }.getOrNull() else null

    private fun JsonElement.asLongOrNull(): Long? =
        if (isJsonPrimitive) runCatching { asLong }.getOrNull() else null

    private fun JsonElement.asDoubleOrNull(): Double? =
        if (isJsonPrimitive) runCatching { asDouble }.getOrNull() else null

    private fun JsonElement.asCreatorString(): String? = when {
        isJsonPrimitive -> asStringOrNull()
        isJsonArray -> asJsonArray.mapNotNull { it.asStringOrNull()?.takeIf(String::isNotBlank) }
            .joinToString(", ")
            .takeIf { it.isNotBlank() }
        else -> null
    }
}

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
                val text = response.body?.string().orEmpty()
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
