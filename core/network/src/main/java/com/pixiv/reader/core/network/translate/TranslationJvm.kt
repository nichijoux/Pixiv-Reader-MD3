package com.pixiv.reader.core.network.translate

import com.google.gson.Gson
import java.util.Locale
import okhttp3.HttpUrl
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

private fun endpoint(raw: String): HttpUrl? {
    if (raw.any(Char::isISOControl)) return null
    return raw.trim().toHttpUrlOrNull()?.takeIf {
        it.username.isEmpty() && it.password.isEmpty() && it.fragment == null
    }
}

// 只改路径，保留自托管服务的查询参数和已编码的路径段。
private fun HttpUrl.withPath(path: String) = newBuilder().encodedPath(path).build().toString()

internal fun TranslationSettings.Companion.resolveLibreUrl(raw: String): String? {
    val url = endpoint(raw) ?: return null
    val path = url.encodedPath.trimEnd('/')
    return url.withPath(if (path.endsWith("/translate", true)) path else "$path/translate")
}

internal fun TranslationSettings.Companion.resolveLlmUrl(raw: String): String? {
    val base = raw.trim()
    val url = endpoint(base.removeSuffix("#")) ?: return null
    if (base.endsWith('#')) return url.toString()
    val path = url.encodedPath.trimEnd('/')
    return url.withPath(when {
        path.endsWith("/chat/completions", true) -> path
        path.isEmpty() -> "/v1/chat/completions"
        else -> "$path/chat/completions"
    })
}

internal fun TranslationSettings.Companion.resolveLlmModelsUrl(raw: String): String? {
    val url = endpoint(raw.trim().removeSuffix("#")) ?: return null
    val path = url.encodedPath.trimEnd('/')
    return url.withPath(when {
        path.endsWith("/models", true) -> path
        path.endsWith("/chat/completions", true) -> path.dropLast("/chat/completions".length) + "/models"
        path.isEmpty() -> "/v1/models"
        else -> "$path/models"
    })
}

// 旧配置即使已不能用来发请求，确认框仍应显示去除登录字段和查询参数的主机名。
fun TranslationSettings.translationHost(): String? {
    val address = when (providerEnum) {
        TranslationProvider.CUSTOM_LLM -> llmBaseUrl
        TranslationProvider.LIBRE_TRANSLATE -> libreEndpoint
        else -> return null
    }
    return address.trim().removeSuffix("#").toHttpUrlOrNull()?.host
}
