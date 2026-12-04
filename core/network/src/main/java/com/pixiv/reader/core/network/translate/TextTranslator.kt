package com.pixiv.reader.core.network.translate

import com.google.gson.JsonParser
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 轻量免 Key 文本翻译服务：自动按当前应用语言选择目标语种，内置 128 条内存 LRU 缓存防重复请求。
 */
@Singleton
class TextTranslator @Inject constructor() {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private val cache = object : LinkedHashMap<String, String>(CACHE_CAPACITY, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > CACHE_CAPACITY
    }

    suspend fun translate(
        text: String,
        targetLang: String = targetLangForLocale(),
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return@withContext Result.success("")
        val cacheKey = "$targetLang::$cleaned"
        synchronized(cache) { cache[cacheKey] }?.let { cached ->
            return@withContext Result.success(cached)
        }
        runCatching {
            val encoded = URLEncoder.encode(cleaned.take(MAX_QUERY_CHARS), Charsets.UTF_8.name())
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLang&dt=t&q=$encoded"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body.string()
                val translated = parseGoogleTranslateJson(body)
                    ?.takeIf { it.isNotBlank() }
                    ?: error("Empty translation result")
                synchronized(cache) { cache[cacheKey] = translated }
                translated
            }
        }
    }

    companion object {
        private const val CACHE_CAPACITY = 128
        private const val MAX_QUERY_CHARS = 2_000

        fun targetLangForLocale(locale: Locale = Locale.getDefault()): String {
            val lang = locale.language.lowercase(Locale.ROOT)
            if (lang == "zh") {
                val country = locale.country.uppercase(Locale.ROOT)
                val script = locale.script
                return if (country in setOf("TW", "HK", "MO") || script.equals("Hant", ignoreCase = true)) {
                    "zh-TW"
                } else {
                    "zh-CN"
                }
            }
            return lang.ifBlank { "en" }
        }

        fun webTranslateUrl(text: String, targetLang: String = targetLangForLocale()): String {
            val encoded = URLEncoder.encode(text.trim().take(MAX_QUERY_CHARS), Charsets.UTF_8.name())
            return "https://translate.google.com/?sl=auto&tl=$targetLang&text=$encoded&op=translate"
        }

        /** 解析 Google Translate `dt=t` 嵌套数组响应：`[[[translatedChunk, originalChunk, ...], ...], ...]`。 */
        internal fun parseGoogleTranslateJson(body: String): String? {
            val root = runCatching { JsonParser.parseString(body) }.getOrNull()
                ?.takeIf { it.isJsonArray }?.asJsonArray
                ?: return null
            if (root.size() == 0) return null
            val sentences = root[0]?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
            val sb = StringBuilder()
            for (i in 0 until sentences.size()) {
                val seg = sentences[i]?.takeIf { it.isJsonArray }?.asJsonArray ?: continue
                if (seg.size() == 0) continue
                val first = seg[0]
                if (first != null && first.isJsonPrimitive) {
                    val piece = first.asString
                    if (piece.isNotEmpty()) sb.append(piece)
                }
            }
            return sb.toString().trim().takeIf { it.isNotEmpty() }
        }
    }
}
