package com.pixiv.reader.core.network.translate

import com.google.gson.Gson
import java.util.Locale
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

fun TranslationSettings.effectiveTargetLang(locale: Locale = Locale.getDefault()): String =
    if (targetLanguageEnum == TranslationTargetLanguage.AUTO) {
        TextTranslator.targetLangForLocale(locale)
    } else {
        targetLanguageEnum.code
    }

fun TranslationSettings.validate(): Result<TranslationSettings> = runCatching {
    val clean = sanitized()
    when (clean.providerEnum) {
        TranslationProvider.LIBRE_TRANSLATE ->
            require(TranslationSettings.resolveLibreUrl(clean.libreEndpoint) != null) { "Invalid LibreTranslate URL" }
        TranslationProvider.CUSTOM_LLM -> {
            require(TranslationSettings.resolveLlmUrl(clean.llmBaseUrl) != null) { "Invalid LLM API URL" }
            require(clean.llmModel.isNotBlank()) { "LLM model is required" }
        }
        else -> Unit
    }
    clean
}

private val gson = Gson()

fun TranslationSettings.Companion.fromJson(raw: String?): TranslationSettings =
    if (raw.isNullOrBlank()) TranslationSettings()
    else runCatching { gson.fromJson(raw, TranslationSettings::class.java)?.sanitized() }.getOrNull()
        ?: TranslationSettings()

fun TranslationSettings.Companion.toJson(settings: TranslationSettings): String = gson.toJson(settings.sanitized())

internal fun TranslationSettings.Companion.resolveLibreUrl(raw: String): String? {
    val trimmed = raw.trim().trimEnd('/')
    if (trimmed.isEmpty()) return null
    val url = if (trimmed.endsWith("/translate", ignoreCase = true)) trimmed else "$trimmed/translate"
    return url.toHttpUrlOrNull()?.takeIf { it.scheme == "http" || it.scheme == "https" }?.toString()
}

/** 末尾 `#` 强制原样；已含 `/chat/completions` 原样；空路径补 `/v1/chat/completions`；其余补 `/chat/completions`。 */
internal fun TranslationSettings.Companion.resolveLlmUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val forceExact = trimmed.endsWith("#")
    val cleaned = if (forceExact) trimmed.dropLast(1).trim() else trimmed.trimEnd('/')
    val parsed = cleaned.toHttpUrlOrNull()?.takeIf { it.scheme == "http" || it.scheme == "https" } ?: return null
    if (forceExact || cleaned.endsWith("/chat/completions", ignoreCase = true)) return parsed.toString()
    val suffix = if (parsed.pathSegments.any { it.isNotEmpty() }) "/chat/completions" else "/v1/chat/completions"
    return "$cleaned$suffix".toHttpUrlOrNull()?.toString()
}

internal fun TranslationSettings.Companion.resolveLlmModelsUrl(raw: String): String? {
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

fun TranslationSettings.translationHost(): String? {
    val endpoint = when (providerEnum) {
        TranslationProvider.CUSTOM_LLM -> llmBaseUrl
        TranslationProvider.LIBRE_TRANSLATE -> libreEndpoint
        else -> return null
    }
    return endpoint.trim().removeSuffix("#").toHttpUrlOrNull()?.host
}
