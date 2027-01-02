package com.pixiv.reader.core.network.translate

import com.pixiv.reader.core.network.session.ConnectionOwner
import com.pixiv.reader.shared.Translations
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.google.gson.JsonParser
import com.pixiv.reader.core.network.download.executeCancellable
import java.net.Proxy
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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

/**
 * 多引擎文本翻译服务（Google / 微软 Bing / MyMemory / LibreTranslate / 自定义 LLM），
 * 复用应用代理配置（本地地址自动直连），内置 128 条 LRU 缓存，由宿主负责持久化。
 */
class TextTranslator internal constructor(
    initialSettings: TranslationSettings,
    private val persistSettings: (TranslationSettings) -> Unit,
    private val resolveProxy: () -> Proxy?,
    private val baseClient: OkHttpClient,
    private val nowMs: () -> Long,
    private val connection: () -> Long? = { 0L },
) {

    internal constructor(
        initialSettings: TranslationSettings = TranslationSettings(),
        client: OkHttpClient,
        persistSettings: (TranslationSettings) -> Unit = {},
        nowMs: () -> Long = System::currentTimeMillis,
        connection: () -> Long? = { 0L },
    ) : this(initialSettings, persistSettings, { null }, client, nowMs, connection)

    private val _settings = MutableStateFlow(initialSettings.sanitized())
    val settings: StateFlow<TranslationSettings> = _settings.asStateFlow()

    val client = object : Translations {
        override val settings = this@TextTranslator.settings
        override fun language(settings: TranslationSettings) = settings.effectiveTargetLang()
        override fun host(settings: TranslationSettings) = settings.translationHost()
        override fun browserUrl(text: String, language: String) = webTranslateUrl(text, language)
        override suspend fun translate(text: String, language: String, approved: TranslationSettings?) =
            this@TextTranslator.translate(text, language, approved).getOrThrow()

        override suspend fun save(settings: TranslationSettings) = withContext(Dispatchers.IO) { this@TextTranslator.applySettings(settings) }
        override suspend fun savePreset(preset: LlmPreset) = withContext(Dispatchers.IO) { this@TextTranslator.saveLlmPreset(preset) }
        override suspend fun deletePreset(name: String) = withContext(Dispatchers.IO) { this@TextTranslator.deleteLlmPreset(name) }
        override suspend fun listModels(endpoint: String, key: String) = this@TextTranslator.fetchLlmModels(endpoint, key)
        override suspend fun test(settings: TranslationSettings, text: String) = this@TextTranslator.testTranslation(settings, text)
    }

    private val cache = object : LinkedHashMap<String, String>(CACHE_CAPACITY, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > CACHE_CAPACITY
    }

    // 复用按 (proxy, isLlm) 缓存的客户端派生实例，避免每次翻译重复 build OkHttpClient
    private val clientCache = HashMap<Pair<Proxy?, Boolean>, OkHttpClient>(4)

    private var msToken: String? = null
    private var msTokenExpireAtMs: Long = 0L

    private fun currentVersion(): Long = connection() ?: throw CancellationException("Translation session changed")

    private suspend fun <T> request(action: suspend (Long) -> T): T {
        val owner = currentVersion()
        return withContext(Dispatchers.IO) {
            if (owner != connection()) throw CancellationException("Translation connection changed")
            try {
                action(owner)
            } finally {
                currentCoroutineContext().ensureActive()
                if (owner != connection()) throw CancellationException("Translation connection changed")
            }
        }
    }

    internal fun cancelRequests() {
        baseClient.dispatcher.cancelAll()
        baseClient.connectionPool.evictAll()
        synchronized(clientCache) { clientCache.clear() }
        synchronized(cache) { cache.clear() }
    }

    private fun save(next: TranslationSettings) {
        currentVersion()
        persistSettings(next)
        currentVersion()
        _settings.value = next
    }

    @Synchronized
    fun applySettings(value: TranslationSettings) {
        val validated = value.validate().getOrThrow().copy(llmPresets = _settings.value.llmPresets)
        save(validated)
        synchronized(cache) { cache.clear() }
    }

    @Synchronized
    fun saveLlmPreset(preset: LlmPreset) {
        val clean = preset.sanitizedOrNull() ?: error("Invalid preset")
        require(TranslationSettings.resolveLlmUrl(clean.baseUrl) != null) { "Invalid LLM API URL" }
        save(_settings.value.withPreset(clean))
    }

    @Synchronized
    fun deleteLlmPreset(name: String) {
        save(_settings.value.withoutPreset(name))
    }

    suspend fun fetchLlmModels(baseUrl: String, apiKey: String): Result<List<String>> = request {
        try {
            val url = requireNotNull(TranslationSettings.resolveLlmModelsUrl(baseUrl))
            val trimmedKey = apiKey.trim()
            val req = Request.Builder().url(url)
                .header("Accept", "application/json")
                .apply { if (trimmedKey.isNotEmpty()) header("Authorization", "Bearer $trimmedKey") }
                .build()
            val models = parseLlmModelsJson(executeChecked(req))
            if (models.isEmpty()) throw TranslationException(TranslationFailure.EMPTY)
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
    ): Result<String> = request { owner ->
        val bounded = text.translationPrefix(MAX_TEXT_CHARS)
        if (bounded.isEmpty()) return@request Result.success("")
        val active = overrideSettings ?: _settings.value
        val resolvedTarget = targetLang?.takeIf { it.isNotBlank() } ?: active.effectiveTargetLang()
        val cacheKey = if (overrideSettings == null) "${active.cacheKeyPrefix(resolvedTarget)}::$bounded" else null
        if (cacheKey != null) {
            synchronized(cache) { cache[cacheKey] }?.let { return@request Result.success(it) }
        }
        try {
            val cfg = if (overrideSettings != null) active.validate().getOrThrow() else active
            val translated = when (cfg.providerEnum) {
                TranslationProvider.GOOGLE -> translateGoogle(bounded, resolvedTarget)
                TranslationProvider.MICROSOFT -> translateMicrosoft(bounded, resolvedTarget)
                TranslationProvider.MYMEMORY -> translateMyMemory(bounded, resolvedTarget)
                TranslationProvider.LIBRE_TRANSLATE -> translateLibre(bounded, resolvedTarget, cfg)
                TranslationProvider.CUSTOM_LLM -> translateLlm(bounded, resolvedTarget, cfg)
            }
            currentCoroutineContext().ensureActive()
            if (cacheKey != null) synchronized(cache) {
                if (owner == connection() && _settings.value === active) cache[cacheKey] = translated
            }
            Result.success(translated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun testTranslation(draft: TranslationSettings, sampleText: String): TranslationTestResult =
        request {
            val startNs = System.nanoTime()
            val result = translate(sampleText, overrideSettings = draft)
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
            result.fold(
                onSuccess = { TranslationTestResult(translatedText = it, latencyMs = elapsedMs) },
                onFailure = { it.translationTestFailure(elapsedMs) },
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
                val detail = if (request.method == "POST" || request.header("Authorization") != null) null else extractErrorMessage(body)
                error(if (detail != null) "HTTP ${resp.code}: $detail" else "HTTP ${resp.code}")
            }
            body
        }

    private fun String?.orTranslationFailure() = this ?: throw TranslationException(TranslationFailure.EMPTY)

    private suspend fun translateGoogle(text: String, targetLang: String): String {
        val req = Request.Builder()
            .url("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLang&dt=t")
            .header("User-Agent", BROWSER_UA)
            .post(FormBody.Builder().add("q", text).build())
            .build()
        return parseGoogleTranslateJson(executeChecked(req)).orTranslationFailure()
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
        if (code !in 200..299) error("HTTP $code")
        return parseMicrosoftTranslateJson(body).orTranslationFailure()
    }

    private val tokenLock = Mutex()

    private suspend fun getMicrosoftToken(client: OkHttpClient, rejected: String? = null): String {
        tokenLock.withLock {
            // 只淘汰本次被拒绝的令牌，不覆盖其它并发翻译刚换好的令牌。
            if (rejected != null && msToken == rejected) msToken = null
            msToken?.takeIf { nowMs() < msTokenExpireAtMs }?.let { return it }
            val req = Request.Builder().url("https://edge.microsoft.com/translate/auth").header("User-Agent", BROWSER_UA).build()
            val token = client.newCall(req).executeCancellable {
                if (!it.isSuccessful) error("HTTP ${it.code}")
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
        return splitTextIntoChunks(text, MY_MEMORY_CHARS).map { chunk ->
            val q = URLEncoder.encode(chunk, Charsets.UTF_8.name())
            val req = Request.Builder()
                .url("https://api.mymemory.translated.net/get?q=$q&langpair=$langPair")
                .header("User-Agent", BROWSER_UA)
                .build()
            parseMyMemoryJson(executeChecked(req)).orTranslationFailure()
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
        return parseLibreTranslateJson(executeChecked(req)).orTranslationFailure()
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
        return parseLlmTranslateJson(executeChecked(req, isLlm = true)).orTranslationFailure()
    }

    companion object {
        // 密钥只跟随登录账号。Android 改代理后保留设置和预设，正在执行的翻译仍绑定原连接。
        internal fun forAccount(
            owner: ConnectionOwner,
            raw: String?,
            active: () -> ConnectionOwner = { owner },
            persist: (String) -> Unit,
        ): TextTranslator {
            val uid = owner.uid
            val generation = owner.revision.generation
            fun current() = active().takeIf { it.revision.generation == generation && it.isCurrent() }
            return TextTranslator(
                initialSettings = TranslationSettings.fromJson(raw.takeIf { uid > 0 }),
                persistSettings = { value ->
                    val client = current() ?: throw CancellationException("Translation session changed")
                    if (uid > 0) client.saveIfCurrent { persist(TranslationSettings.toJson(value)) }
                },
                resolveProxy = { active().network.proxy },
                baseClient = httpClient { current() != null },
                nowMs = System::currentTimeMillis,
                connection = { current()?.revision?.connection },
            )
        }

        private fun httpClient(current: () -> Boolean) = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .addInterceptor { chain ->
                if (!current()) throw java.io.IOException("Translation session changed")
                chain.proceed(chain.request())
            }.build()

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

        private fun String.translationPrefix(limit: Int): String {
            val clean = trim()
            return clean.take(if (clean.length > limit && clean[limit - 1].isHighSurrogate()) limit - 1 else limit)
        }

        fun webTranslateUrl(text: String, targetLang: String = targetLangForLocale()): String {
            val encoded = URLEncoder.encode(text.translationPrefix(2_000), Charsets.UTF_8.name())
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

        internal fun splitTextIntoChunks(text: String, maxChars: Int): List<String> = buildList {
            var start = 0
            while (start < text.length) {
                val end = text.translationSliceEnd(start, myMemory = true, maxChars = maxChars)
                val part = text.substring(start, end).trim()
                if (part.isNotEmpty()) add(part)
                start = end
            }
        }

        private fun json(body: String) = runCatching { JsonParser.parseString(body) }.getOrNull()
        private fun JsonElement?.field(name: String) = (this as? JsonObject)?.get(name)
        private fun JsonElement?.firstItem() = (this as? JsonArray)?.firstOrNull()
        private fun JsonElement?.text() = (this as? JsonPrimitive)?.asString

        internal fun parseGoogleTranslateJson(body: String): String? {
            val sentences = json(body).firstItem() as? JsonArray ?: return null
            return buildString {
                for (segment in sentences) segment.firstItem().text()?.let { append(it) }
            }.trim().ifEmpty { null }
        }

        internal fun parseMicrosoftTranslateJson(body: String): String? =
            json(body).firstItem().field("translations").firstItem().field("text").text()?.trim()?.ifEmpty { null }

        internal fun parseMyMemoryJson(body: String): String? {
            val root = json(body) ?: return null
            val status = root.field("responseStatus").text()?.toIntOrNull()
            if (status != null && status != 200) {
                error(root.field("responseDetails").text()?.ifBlank { null } ?: "MyMemory status $status")
            }
            val raw = root.field("responseData").field("translatedText").text() ?: return null
            return Parser.unescapeEntities(raw, false).trim().ifEmpty { null }
        }

        internal fun parseLibreTranslateJson(body: String): String? {
            val root = json(body) ?: return null
            if (!root.field("error").text().isNullOrBlank()) throw TranslationException(TranslationFailure.SERVICE)
            return root.field("translatedText").text()?.trim()?.ifEmpty { null }
        }

        internal fun parseLlmTranslateJson(body: String): String? {
            val content = json(body).field("choices").firstItem().field("message").field("content")
            val raw = if (content is JsonArray) buildString {
                for (piece in content) piece.field("text").text()?.let { append(it) }
            } else content.text() ?: return null
            return THINK_TAG_REGEX.replace(raw, "").trim().ifEmpty { null }
        }

        internal fun parseLlmModelsJson(body: String): List<String> {
            val root = json(body)
            val array = root as? JsonArray ?: root.field("data") as? JsonArray
                ?: root.field("models") as? JsonArray ?: return emptyList()
            return array.mapNotNull { item ->
                (item.text() ?: item.field("id").text() ?: item.field("name").text())?.trim()?.ifEmpty { null }
            }.distinct().sorted()
        }

        internal fun extractErrorMessage(body: String): String? {
            val root = json(body) ?: return null
            val err = root.field("error")
            return (err.text() ?: err.field("message").text() ?: root.field("message").text()
                ?: root.field("detail").text())?.trim()?.ifEmpty { null }
        }
    }
}
