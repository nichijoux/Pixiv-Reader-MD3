package com.pixiv.reader.core.network.translate

import androidx.annotation.Keep
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pixiv.reader.core.network.download.executeCancellable
import com.pixiv.reader.core.network.session.PixivRepository
import com.tencent.mmkv.MMKV
import java.net.Proxy
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.parser.Parser

enum class TranslationProvider(val id: String) {
    GOOGLE("google"),
    MICROSOFT("microsoft"),
    MYMEMORY("mymemory"),
    LIBRE_TRANSLATE("libre_translate"),
    CUSTOM_LLM("custom_llm");

    companion object {
        fun fromId(raw: String?): TranslationProvider = entries.firstOrNull { it.id == raw } ?: GOOGLE
    }
}

enum class TranslationTargetLanguage(
    val code: String,
    val nativeLabel: String,
    val llmName: String,
) {
    AUTO("auto", "", ""),
    ZH_CN("zh-CN", "简体中文", "Simplified Chinese"),
    ZH_TW("zh-TW", "繁體中文", "Traditional Chinese"),
    EN("en", "English", "English"),
    JA("ja", "日本語", "Japanese"),
    KO("ko", "한국어", "Korean");

    companion object {
        fun fromCode(raw: String?): TranslationTargetLanguage = entries.firstOrNull { it.code == raw } ?: AUTO
    }
}

data class TranslationTestResult(
    val translatedText: String? = null,
    val latencyMs: Long = 0L,
    val errorMessage: String? = null,
) {
    val isSuccess: Boolean get() = translatedText != null && errorMessage == null
}

@Keep
data class LlmPreset(
    val name: String = "",
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
    val systemPrompt: String = "",
) {
    fun sanitizedOrNull(): LlmPreset? {
        val cleanName = (name as String?).orEmpty().trim()
        val cleanUrl = (baseUrl as String?).orEmpty().trim()
        if (cleanName.isEmpty() || cleanUrl.isEmpty()) return null
        return LlmPreset(
            name = cleanName,
            baseUrl = cleanUrl,
            apiKey = (apiKey as String?).orEmpty().trim(),
            model = (model as String?).orEmpty().trim(),
            systemPrompt = (systemPrompt as String?).orEmpty().trim(),
        )
    }
}

@Keep
data class TranslationSettings(
    val provider: String = TranslationProvider.GOOGLE.id,
    val targetLanguage: String = TranslationTargetLanguage.AUTO.code,
    val libreEndpoint: String = DEFAULT_LIBRE_ENDPOINT,
    val libreApiKey: String = "",
    val llmBaseUrl: String = DEFAULT_LLM_BASE_URL,
    val llmApiKey: String = "",
    val llmModel: String = DEFAULT_LLM_MODEL,
    val llmSystemPrompt: String = "",
    val llmPresets: List<LlmPreset> = emptyList(),
) {
    val providerEnum: TranslationProvider get() = TranslationProvider.fromId(provider)
    val targetLanguageEnum: TranslationTargetLanguage get() = TranslationTargetLanguage.fromCode(targetLanguage)

    fun effectiveTargetLang(locale: Locale = Locale.getDefault()): String =
        if (targetLanguageEnum == TranslationTargetLanguage.AUTO) {
            TextTranslator.targetLangForLocale(locale)
        } else {
            targetLanguageEnum.code
        }

    /** 兜底防 Gson UnsafeAllocator 反序列化缺失键写入 null。 */
    fun sanitized(): TranslationSettings = TranslationSettings(
        provider = TranslationProvider.fromId(provider as String?).id,
        targetLanguage = TranslationTargetLanguage.fromCode(targetLanguage as String?).code,
        libreEndpoint = (libreEndpoint as String?).orEmpty().trim(),
        libreApiKey = (libreApiKey as String?).orEmpty().trim(),
        llmBaseUrl = (llmBaseUrl as String?).orEmpty().trim(),
        llmApiKey = (llmApiKey as String?).orEmpty().trim(),
        llmModel = (llmModel as String?).orEmpty().trim(),
        llmSystemPrompt = (llmSystemPrompt as String?).orEmpty().trim(),
        llmPresets = (llmPresets as List<LlmPreset>?).orEmpty().mapNotNull { it.sanitizedOrNull() },
    )

    fun validate(): Result<TranslationSettings> = runCatching {
        val clean = sanitized()
        when (clean.providerEnum) {
            TranslationProvider.LIBRE_TRANSLATE ->
                require(resolveLibreUrl(clean.libreEndpoint) != null) { "Invalid LibreTranslate URL" }
            TranslationProvider.CUSTOM_LLM -> {
                require(resolveLlmUrl(clean.llmBaseUrl) != null) { "Invalid LLM API URL" }
                require(clean.llmModel.isNotBlank()) { "LLM model is required" }
            }
            else -> Unit
        }
        clean
    }

    fun cacheKeyPrefix(targetLang: String): String = when (providerEnum) {
        TranslationProvider.LIBRE_TRANSLATE -> "$provider:$targetLang:$libreEndpoint"
        TranslationProvider.CUSTOM_LLM -> "$provider:$targetLang:$llmBaseUrl:$llmModel:${llmSystemPrompt.hashCode()}"
        else -> "$provider:$targetLang"
    }

    companion object {
        const val DEFAULT_LIBRE_ENDPOINT = "https://libretranslate.com/translate"
        const val DEFAULT_LLM_BASE_URL = "https://api.openai.com/v1"
        const val DEFAULT_LLM_MODEL = "gpt-4o-mini"
        private val gson = Gson()

        fun fromJson(raw: String?): TranslationSettings =
            if (raw.isNullOrBlank()) TranslationSettings()
            else runCatching { gson.fromJson(raw, TranslationSettings::class.java)?.sanitized() }.getOrNull()
                ?: TranslationSettings()

        fun toJson(settings: TranslationSettings): String = gson.toJson(settings.sanitized())

        internal fun resolveLibreUrl(raw: String): String? {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return null
            val url = if (trimmed.endsWith("/translate", ignoreCase = true)) trimmed else "$trimmed/translate"
            return url.toHttpUrlOrNull()?.takeIf { it.scheme == "http" || it.scheme == "https" }?.toString()
        }

        /** 末尾 `#` 强制原样；已含 `/chat/completions` 原样；空路径补 `/v1/chat/completions`；其余补 `/chat/completions`。 */
        internal fun resolveLlmUrl(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val forceExact = trimmed.endsWith("#")
            val cleaned = if (forceExact) trimmed.dropLast(1).trim() else trimmed.trimEnd('/')
            val parsed = cleaned.toHttpUrlOrNull()?.takeIf { it.scheme == "http" || it.scheme == "https" } ?: return null
            if (forceExact || cleaned.endsWith("/chat/completions", ignoreCase = true)) return parsed.toString()
            val suffix = if (parsed.pathSegments.any { it.isNotEmpty() }) "/chat/completions" else "/v1/chat/completions"
            return "$cleaned$suffix".toHttpUrlOrNull()?.toString()
        }

        internal fun resolveLlmModelsUrl(raw: String): String? {
            val cleaned = raw.trim().removeSuffix("#").trim().trimEnd('/')
            if (cleaned.isEmpty()) return null
            val parsed = cleaned.toHttpUrlOrNull()?.takeIf { it.scheme == "http" || it.scheme == "https" } ?: return null
            val target = when {
                cleaned.endsWith("/models", ignoreCase = true) -> cleaned
                cleaned.endsWith("/chat/completions", ignoreCase = true) ->
                    cleaned.dropLast("/chat/completions".length) + "/models"
                parsed.pathSegments.any { it.isNotEmpty() } -> "$cleaned/models"
                else -> "$cleaned/v1/models"
            }
            return target.toHttpUrlOrNull()?.toString()
        }
    }
}

/**
 * 多引擎文本翻译服务（Google / 微软 Bing / MyMemory / LibreTranslate / 自定义 LLM），
 * 复用应用代理配置（本地地址自动直连），内置 128 条 LRU 缓存与 MMKV 持久化。
 */
@Singleton
class TextTranslator private constructor(
    initialSettings: TranslationSettings,
    private val persistSettings: (TranslationSettings) -> Unit,
    private val resolveProxy: () -> Proxy?,
    private val baseClient: OkHttpClient,
    private val nowMs: () -> Long,
) {
    @Inject
    constructor(mmkv: MMKV, pixivRepository: PixivRepository) : this(
        initialSettings = TranslationSettings.fromJson(mmkv.decodeString(SETTINGS_KEY)),
        persistSettings = { check(mmkv.encode(SETTINGS_KEY, TranslationSettings.toJson(it))) },
        resolveProxy = { runCatching { pixivRepository.settings.build().proxy }.getOrNull() },
        baseClient = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build(),
        nowMs = System::currentTimeMillis,
    )

    internal constructor(
        initialSettings: TranslationSettings = TranslationSettings(),
        client: OkHttpClient,
        persistSettings: (TranslationSettings) -> Unit = {},
        nowMs: () -> Long = System::currentTimeMillis,
    ) : this(initialSettings.sanitized(), persistSettings, { null }, client, nowMs)

    private val _settings = MutableStateFlow(initialSettings.sanitized())
    val settings: StateFlow<TranslationSettings> = _settings.asStateFlow()

    private val cache = object : LinkedHashMap<String, String>(CACHE_CAPACITY, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > CACHE_CAPACITY
    }

    // 复用按 (proxy, isLlm) 缓存的客户端派生实例，避免每次翻译重复 build OkHttpClient
    private val clientCache = HashMap<Pair<Proxy?, Boolean>, OkHttpClient>(4)

    private var msToken: String? = null
    private var msTokenExpireAtMs: Long = 0L

    @Synchronized
    fun applySettings(value: TranslationSettings) {
        val validated = value.validate().getOrThrow().copy(llmPresets = _settings.value.llmPresets)
        persistSettings(validated)
        _settings.value = validated
        synchronized(cache) { cache.clear() }
    }

    @Synchronized
    fun saveLlmPreset(preset: LlmPreset) {
        val clean = preset.sanitizedOrNull() ?: error("Invalid preset")
        require(TranslationSettings.resolveLlmUrl(clean.baseUrl) != null) { "Invalid LLM API URL" }
        val updated = _settings.value.llmPresets.filterNot { it.name.equals(clean.name, ignoreCase = true) } + clean
        val next = _settings.value.copy(llmPresets = updated)
        persistSettings(next)
        _settings.value = next
    }

    @Synchronized
    fun deleteLlmPreset(name: String) {
        val updated = _settings.value.llmPresets.filterNot { it.name.equals(name.trim(), ignoreCase = true) }
        val next = _settings.value.copy(llmPresets = updated)
        persistSettings(next)
        _settings.value = next
    }

    suspend fun fetchLlmModels(baseUrl: String, apiKey: String): Result<List<String>> = withContext(Dispatchers.IO) {
        try {
            val url = TranslationSettings.resolveLlmModelsUrl(baseUrl) ?: error("Invalid LLM API URL")
            val trimmedKey = apiKey.trim()
            val req = Request.Builder().url(url)
                .header("Accept", "application/json")
                .apply { if (trimmedKey.isNotEmpty()) header("Authorization", "Bearer $trimmedKey") }
                .build()
            val models = parseLlmModelsJson(executeChecked(req))
            if (models.isEmpty()) error("No models found")
            Result.success(models)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun translate(
        text: String,
        targetLang: String? = null,
        overrideSettings: TranslationSettings? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return@withContext Result.success("")
        val active = overrideSettings ?: _settings.value
        val resolvedTarget = targetLang?.takeIf { it.isNotBlank() } ?: active.effectiveTargetLang()
        val cacheKey = if (overrideSettings == null) "${active.cacheKeyPrefix(resolvedTarget)}::$cleaned" else null
        if (cacheKey != null) {
            synchronized(cache) { cache[cacheKey] }?.let { return@withContext Result.success(it) }
        }
        try {
            val cfg = if (overrideSettings != null) active.validate().getOrThrow() else active
            val bounded = cleaned.take(MAX_TEXT_CHARS)
            val translated = when (cfg.providerEnum) {
                TranslationProvider.GOOGLE -> translateGoogle(bounded, resolvedTarget)
                TranslationProvider.MICROSOFT -> translateMicrosoft(bounded, resolvedTarget)
                TranslationProvider.MYMEMORY -> translateMyMemory(bounded, resolvedTarget)
                TranslationProvider.LIBRE_TRANSLATE -> translateLibre(bounded, resolvedTarget, cfg)
                TranslationProvider.CUSTOM_LLM -> translateLlm(bounded, resolvedTarget, cfg)
            }
            if (cacheKey != null) synchronized(cache) { cache[cacheKey] = translated }
            Result.success(translated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun testTranslation(draft: TranslationSettings, sampleText: String): TranslationTestResult =
        withContext(Dispatchers.IO) {
            val startNs = System.nanoTime()
            val result = translate(sampleText, overrideSettings = draft)
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
            result.fold(
                onSuccess = { TranslationTestResult(translatedText = it, latencyMs = elapsedMs) },
                onFailure = { TranslationTestResult(latencyMs = elapsedMs, errorMessage = it.message ?: it::class.java.simpleName) },
            )
        }

    private fun clientFor(url: String, isLlm: Boolean = false): OkHttpClient {
        val host = url.toHttpUrlOrNull()?.host.orEmpty().lowercase(Locale.ROOT)
        val proxy = if (host in LOOPBACK_HOSTS) Proxy.NO_PROXY else resolveProxy()
        val key = proxy to isLlm
        return synchronized(clientCache) {
            clientCache.getOrPut(key) {
                if (proxy == null && !isLlm) {
                    baseClient
                } else {
                    baseClient.newBuilder()
                        .readTimeout(if (isLlm) 45 else 15, TimeUnit.SECONDS)
                        .apply { if (proxy != null) proxy(proxy) }
                        .build()
                }
            }
        }
    }

    private suspend fun executeChecked(request: Request, isLlm: Boolean = false): String =
        clientFor(request.url.toString(), isLlm).newCall(request).executeCancellable { resp ->
            val body = resp.body.string()
            if (!resp.isSuccessful) {
                val detail = extractErrorMessage(body)
                error(if (detail != null) "HTTP ${resp.code}: $detail" else "HTTP ${resp.code}")
            }
            body
        }

    private suspend fun translateGoogle(text: String, targetLang: String): String {
        val req = Request.Builder()
            .url("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLang&dt=t")
            .header("User-Agent", BROWSER_UA)
            .post(FormBody.Builder().add("q", text).build())
            .build()
        return parseGoogleTranslateJson(executeChecked(req)) ?: error("Empty translation result")
    }

    private suspend fun translateMicrosoft(text: String, targetLang: String): String {
        val msTarget = when (targetLang.lowercase(Locale.ROOT)) {
            "zh", "zh-cn", "zh-hans" -> "zh-Hans"
            "zh-tw", "zh-hk", "zh-mo", "zh-hant" -> "zh-Hant"
            else -> targetLang
        }
        val url = "https://api-edge.cognitive.microsofttranslator.com/translate?from=&to=$msTarget&api-version=3.0"
        val bodyJson = JsonArray().apply { add(JsonObject().apply { addProperty("Text", text) }) }.toString()
        val client = clientFor(url)
        suspend fun call(token: String) = client.newCall(
            Request.Builder().url(url)
                .header("Authorization", "Bearer $token")
                .header("User-Agent", BROWSER_UA)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build(),
        ).executeCancellable { it.code to it.body.string() }

        val token = getMicrosoftToken(client)
        var (code, body) = call(token)
        if (code == 401) {
            val retry = call(getMicrosoftToken(client, rejected = token))
            code = retry.first
            body = retry.second
        }
        if (code !in 200..299) {
            val detail = extractErrorMessage(body)
            error(if (detail != null) "HTTP $code: $detail" else "HTTP $code")
        }
        return parseMicrosoftTranslateJson(body) ?: error("Empty translation result")
    }

    private val tokenLock = Mutex()

    private suspend fun getMicrosoftToken(client: OkHttpClient, rejected: String? = null): String {
        tokenLock.withLock {
            // 只淘汰本次被拒绝的令牌，不覆盖其它并发翻译刚换好的令牌。
            if (rejected != null && msToken == rejected) msToken = null
            msToken?.takeIf { nowMs() < msTokenExpireAtMs }?.let { return it }
            val req = Request.Builder().url("https://edge.microsoft.com/translate/auth").header("User-Agent", BROWSER_UA).build()
            val token = client.newCall(req).executeCancellable {
                if (!it.isSuccessful) error("Microsoft auth HTTP ${it.code}")
                it.body.string().trim()
            }
            if (token.isBlank()) error("Empty Microsoft auth token")
            msToken = token
            msTokenExpireAtMs = nowMs() + 8 * 60 * 1000L
            return token
        }
    }

    private suspend fun translateMyMemory(text: String, targetLang: String): String {
        val src = detectSourceLangForMyMemory(text, targetLang)
        val langPair = URLEncoder.encode("$src|$targetLang", Charsets.UTF_8.name())
        return splitTextIntoChunks(text, 420).map { chunk ->
            val q = URLEncoder.encode(chunk, Charsets.UTF_8.name())
            val req = Request.Builder()
                .url("https://api.mymemory.translated.net/get?q=$q&langpair=$langPair")
                .header("User-Agent", BROWSER_UA)
                .build()
            parseMyMemoryJson(executeChecked(req)) ?: error("Empty translation result")
        }.joinToString("\n").trim()
    }

    private suspend fun translateLibre(text: String, targetLang: String, cfg: TranslationSettings): String {
        val url = TranslationSettings.resolveLibreUrl(cfg.libreEndpoint) ?: error("Invalid LibreTranslate URL")
        val target = when (targetLang.lowercase(Locale.ROOT)) {
            "zh", "zh-cn", "zh-hans" -> "zh"
            "zh-tw", "zh-hk", "zh-mo", "zh-hant" -> "zt"
            else -> targetLang.substringBefore('-').lowercase(Locale.ROOT)
        }
        val payload = JsonObject().apply {
            addProperty("q", text)
            addProperty("source", "auto")
            addProperty("target", target)
            addProperty("format", "text")
            if (cfg.libreApiKey.isNotBlank()) addProperty("api_key", cfg.libreApiKey)
        }.toString()
        val req = Request.Builder().url(url).header("Accept", "application/json").post(payload.toRequestBody(JSON_MEDIA_TYPE)).build()
        return parseLibreTranslateJson(executeChecked(req)) ?: error("Empty translation result")
    }

    private suspend fun translateLlm(text: String, targetLang: String, cfg: TranslationSettings): String {
        val url = TranslationSettings.resolveLlmUrl(cfg.llmBaseUrl) ?: error("Invalid LLM API URL")
        val payload = JsonObject().apply {
            addProperty("model", cfg.llmModel)
            addProperty("stream", false)
            add(
                "messages",
                JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("role", "system")
                        addProperty("content", buildLlmSystemPrompt(cfg.llmSystemPrompt, targetLang))
                    })
                    add(JsonObject().apply {
                        addProperty("role", "user")
                        addProperty("content", text)
                    })
                },
            )
        }.toString()
        val req = Request.Builder().url(url)
            .header("Accept", "application/json")
            .apply { if (cfg.llmApiKey.isNotBlank()) header("Authorization", "Bearer ${cfg.llmApiKey}") }
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return parseLlmTranslateJson(executeChecked(req, isLlm = true)) ?: error("Empty translation result")
    }

    companion object {
        private const val SETTINGS_KEY = "pixiv_translation_v1"
        private const val CACHE_CAPACITY = 128
        private const val MAX_TEXT_CHARS = 5_000
        private const val BROWSER_UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36"
        private val LOOPBACK_HOSTS = setOf("localhost", "127.0.0.1", "::1", "10.0.2.2")
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val THINK_TAG_REGEX = Regex("""<think>[\s\S]*?</think>""", RegexOption.IGNORE_CASE)
        private const val DEFAULT_LLM_PROMPT =
            "Translate the user's text naturally into {target_language}. Preserve line breaks, tone, and emojis. Output ONLY the translation."

        fun targetLangForLocale(locale: Locale = Locale.getDefault()): String {
            val lang = locale.language.lowercase(Locale.ROOT)
            if (lang == "zh") {
                val isHant = locale.country.uppercase(Locale.ROOT) in setOf("TW", "HK", "MO") ||
                    locale.script.equals("Hant", ignoreCase = true)
                return if (isHant) "zh-TW" else "zh-CN"
            }
            return lang.ifBlank { "en" }
        }

        fun webTranslateUrl(text: String, targetLang: String = targetLangForLocale()): String {
            val encoded = URLEncoder.encode(text.trim().take(2_000), Charsets.UTF_8.name())
            return "https://translate.google.com/?sl=auto&tl=$targetLang&text=$encoded&op=translate"
        }

        internal fun detectSourceLangForMyMemory(text: String, targetLang: String): String {
            val lowerTarget = targetLang.lowercase(Locale.ROOT)
            val detected = when {
                text.any { it in '\u3040'..'\u30FF' || it in '\u31F0'..'\u31FF' } -> "ja"
                text.any { it in '\uAC00'..'\uD7AF' || it in '\u1100'..'\u11FF' } -> "ko"
                text.any { it in '\u0400'..'\u04FF' } -> "ru"
                text.any { it in '\u4E00'..'\u9FFF' } -> if (lowerTarget.startsWith("zh")) "ja" else "zh-CN"
                else -> "en"
            }
            return if (detected.equals(targetLang, ignoreCase = true)) {
                if (lowerTarget == "ja") "en" else "ja"
            } else {
                detected
            }
        }

        internal fun buildLlmSystemPrompt(customPrompt: String, targetLang: String): String {
            val langName = TranslationTargetLanguage.entries
                .firstOrNull { it.code.equals(targetLang, ignoreCase = true) && it.llmName.isNotEmpty() }
                ?.llmName ?: targetLang
            val trimmed = customPrompt.trim()
            return when {
                trimmed.isEmpty() -> DEFAULT_LLM_PROMPT.replace("{target_language}", langName)
                "{target_language}" in trimmed -> trimmed.replace("{target_language}", langName)
                else -> "$trimmed\nTarget language: $langName."
            }
        }

        internal fun splitTextIntoChunks(text: String, maxChars: Int): List<String> {
            if (text.length <= maxChars) return listOf(text)
            val chunks = mutableListOf<String>()
            val buf = StringBuilder()
            fun flush() {
                if (buf.isNotEmpty()) {
                    chunks.add(buf.toString().trim())
                    buf.clear()
                }
            }
            for (line in text.split('\n')) {
                if (line.length > maxChars) {
                    flush()
                    for (i in line.indices step maxChars) {
                        chunks.add(line.substring(i, (i + maxChars).coerceAtMost(line.length)))
                    }
                } else if (buf.isNotEmpty() && buf.length + 1 + line.length > maxChars) {
                    flush()
                    buf.append(line)
                } else {
                    if (buf.isNotEmpty()) buf.append('\n')
                    buf.append(line)
                }
            }
            flush()
            return chunks.filter { it.isNotBlank() }
        }

        internal fun parseGoogleTranslateJson(body: String): String? {
            val sentences = runCatching { JsonParser.parseString(body) }.getOrNull()
                ?.takeIf { it.isJsonArray }?.asJsonArray?.takeIf { it.size() > 0 }
                ?.get(0)?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
            return buildString {
                for (el in sentences) {
                    val seg = el?.takeIf { it.isJsonArray }?.asJsonArray ?: continue
                    val piece = seg.takeIf { it.size() > 0 }?.get(0)?.takeIf { it.isJsonPrimitive }?.asString
                    if (!piece.isNullOrEmpty()) append(piece)
                }
            }.trim().takeIf { it.isNotEmpty() }
        }

        internal fun parseMicrosoftTranslateJson(body: String): String? =
            runCatching { JsonParser.parseString(body) }.getOrNull()
                ?.takeIf { it.isJsonArray }?.asJsonArray?.takeIf { it.size() > 0 }
                ?.get(0)?.takeIf { it.isJsonObject }?.asJsonObject
                ?.getAsJsonArray("translations")?.takeIf { it.size() > 0 }
                ?.get(0)?.takeIf { it.isJsonObject }?.asJsonObject
                ?.get("text")?.takeIf { it.isJsonPrimitive }?.asString
                ?.trim()?.takeIf { it.isNotEmpty() }

        internal fun parseMyMemoryJson(body: String): String? {
            val root = runCatching { JsonParser.parseString(body) }.getOrNull()
                ?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
            val status = root.get("responseStatus")?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()
            if (status != null && status != 200) {
                error(root.get("responseDetails")?.takeIf { it.isJsonPrimitive }?.asString?.ifBlank { null } ?: "MyMemory status $status")
            }
            val raw = root.getAsJsonObject("responseData")?.get("translatedText")?.takeIf { it.isJsonPrimitive }?.asString ?: return null
            return Parser.unescapeEntities(raw, false).trim().takeIf { it.isNotEmpty() }
        }

        internal fun parseLibreTranslateJson(body: String): String? {
            val root = runCatching { JsonParser.parseString(body) }.getOrNull()
                ?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
            root.get("error")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }?.let { error(it) }
            return root.get("translatedText")?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotEmpty() }
        }

        internal fun parseLlmTranslateJson(body: String): String? {
            val content = runCatching { JsonParser.parseString(body) }.getOrNull()
                ?.takeIf { it.isJsonObject }?.asJsonObject
                ?.getAsJsonArray("choices")?.takeIf { it.size() > 0 }
                ?.get(0)?.takeIf { it.isJsonObject }?.asJsonObject
                ?.getAsJsonObject("message")?.get("content") ?: return null
            val raw = when {
                content.isJsonPrimitive -> content.asString
                content.isJsonArray -> content.asJsonArray.mapNotNull {
                    it?.takeIf { p -> p.isJsonObject }?.asJsonObject?.get("text")?.takeIf { t -> t.isJsonPrimitive }?.asString
                }.joinToString("")
                else -> return null
            }
            return THINK_TAG_REGEX.replace(raw, "").trim().takeIf { it.isNotEmpty() }
        }

        internal fun parseLlmModelsJson(body: String): List<String> {
            val root = runCatching { JsonParser.parseString(body) }.getOrNull() ?: return emptyList()
            val array = when {
                root.isJsonArray -> root.asJsonArray
                root.isJsonObject -> root.asJsonObject.getAsJsonArray("data")
                    ?: root.asJsonObject.getAsJsonArray("models")
                else -> null
            } ?: return emptyList()
            return array.mapNotNull { el ->
                when {
                    el.isJsonPrimitive -> el.asString
                    el.isJsonObject -> {
                        val obj = el.asJsonObject
                        obj.get("id")?.takeIf { it.isJsonPrimitive }?.asString
                            ?: obj.get("name")?.takeIf { it.isJsonPrimitive }?.asString
                    }
                    else -> null
                }?.trim()?.takeIf { it.isNotEmpty() }
            }.distinct().sorted()
        }

        internal fun extractErrorMessage(body: String): String? {
            val root = runCatching { JsonParser.parseString(body) }.getOrNull()
                ?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
            val err = root.get("error")
            val msg = when {
                err == null -> null
                err.isJsonPrimitive -> err.asString
                err.isJsonObject -> err.asJsonObject.get("message")?.takeIf { it.isJsonPrimitive }?.asString
                else -> null
            } ?: root.get("message")?.takeIf { it.isJsonPrimitive }?.asString
                ?: root.get("detail")?.takeIf { it.isJsonPrimitive }?.asString
            return msg?.trim()?.takeIf { it.isNotEmpty() }
        }
    }
}
