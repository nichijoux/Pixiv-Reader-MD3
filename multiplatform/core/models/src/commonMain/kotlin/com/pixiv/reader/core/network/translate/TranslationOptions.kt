package com.pixiv.reader.core.network.translate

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

// 正文与短文翻译共用请求限制，字节数按 UTF-8 计算，偏移保留 UTF-16 单位。
const val MY_MEMORY_CHARS = 420
private const val MY_MEMORY_BYTES = 500

// 尽量在后半段的句末/空格处切。无断句时按码点切，避免截断代理对。
fun String.translationSliceEnd(from: Int, myMemory: Boolean, maxChars: Int = 2_000): Int {
    require(from in 0..length && maxChars > 0)
    val limit = if (myMemory) minOf(maxChars, MY_MEMORY_CHARS) else maxChars
    if (!myMemory && length - from <= limit) return length
    var pos = from
    var bytes = 0
    var sentence = -1
    var space = -1
    while (pos < length) {
        val ch = this[pos]
        val pair = ch.isHighSurrogate() && getOrNull(pos + 1)?.isLowSurrogate() == true
        val next = pos + if (pair) 2 else 1
        if (next - from > limit && pos > from) break
        if (myMemory) {
            bytes += when {
                pair -> 4
                ch.code <= 0x7f -> 1
                ch.code <= 0x7ff -> 2
                else -> 3
            }
            if (bytes > MY_MEMORY_BYTES) break
        }
        if (ch in "。！？!?；;.\n") sentence = next
        else if (ch.isWhitespace()) space = next
        pos = next
    }
    if (pos == length) return length
    val threshold = from + (pos - from) / 2
    return when {
        sentence > threshold -> sentence
        space > threshold -> space
        else -> pos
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
    val failure: TranslationFailure? = null,
) {
    val isSuccess: Boolean get() = translatedText != null && errorMessage == null && failure == null
}

// 自定义端点可能在异常中回显请求内容。设置页只使用状态码和本地化的失败原因。
fun Throwable.translationTestFailure(latencyMs: Long = 0L): TranslationTestResult {
    val code = message?.takeIf { it.startsWith("HTTP ") }?.substringAfter(' ')?.substringBefore(':')?.toIntOrNull() ?: 0
    return TranslationTestResult(
        latencyMs = latencyMs,
        errorMessage = if (code in 100..599) "HTTP $code" else null,
        failure = (this as? Exception)?.translationFailure() ?: TranslationFailure.SERVICE,
    )
}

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

private fun cleanPresets(raw: List<LlmPreset?>?): List<LlmPreset> {
    if (raw.isNullOrEmpty()) return emptyList()
    val presets = linkedMapOf<String, LlmPreset>()
    for (preset in raw) {
        val clean = preset?.sanitizedOrNull() ?: continue
        val key = clean.name.lowercase()
        presets.remove(key)
        presets[key] = clean
    }
    return presets.values.toList()
}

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

    // 预设是独立保存的列表，编辑表单和放弃判定只比较正在使用的配置。
    fun form(): TranslationSettings = if (llmPresets.isEmpty()) this else copy(llmPresets = emptyList())

    fun withPreset(preset: LlmPreset) = copy(llmPresets = cleanPresets(llmPresets + preset))

    fun withoutPreset(name: String): TranslationSettings {
        val key = name.trim().lowercase()
        return copy(llmPresets = llmPresets.filterNot { it.name.lowercase() == key })
    }

    fun changedFrom(saved: TranslationSettings): Boolean =
        this != saved && form().sanitized() != saved.form().sanitized()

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
        llmPresets = cleanPresets(llmPresets),
    )

    fun cacheKeyPrefix(targetLang: String): String = when (providerEnum) {
        TranslationProvider.LIBRE_TRANSLATE -> "$provider:$targetLang:$libreEndpoint"
        TranslationProvider.CUSTOM_LLM -> "$provider:$targetLang:$llmBaseUrl:$llmModel:${llmSystemPrompt.hashCode()}"
        else -> "$provider:$targetLang"
    }

    companion object {
        const val DEFAULT_LIBRE_ENDPOINT = "https://libretranslate.com/translate"
        const val DEFAULT_LLM_BASE_URL = "https://api.openai.com/v1"
        const val DEFAULT_LLM_MODEL = "gpt-4o-mini"
    }
}
