package com.pixiv.reader.desktop.network

import com.pixiv.api.network.PixivNetwork
import com.pixiv.reader.core.network.translate.*
import com.pixiv.reader.shared.Translations
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/** 单账号翻译服务。与站点请求完全分开，既不使用站点 Cookie，也不把翻译密钥放入普通配置或备份。 */
internal class DesktopTranslations(
    private val uid: Long,
    private val store: AccountStore,
    network: PixivNetwork,
    private val current: () -> Boolean,
) : Translations, AutoCloseable {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .addInterceptor { chain ->
            if (!current()) throw java.io.IOException("Session changed")
            chain.proceed(chain.request())
        }.build()
    private val client = TextTranslator(
        initialSettings = TranslationSettings.fromJson(store.translation(uid)),
        persistSettings = {
            check(current())
            if (uid > 0) store.saveTranslation(uid, TranslationSettings.toJson(it))
        },
        resolveProxy = { network.proxy },
        baseClient = http, nowMs = System::currentTimeMillis,
    )
    override val settings = client.settings

    private suspend fun <T> scoped(action: suspend () -> T) = withContext(Dispatchers.IO) {
        if (!current()) throw CancellationException("Session changed")
        val result = action()
        if (!current()) throw CancellationException("Session changed")
        result
    }

    override suspend fun save(settings: TranslationSettings) = scoped { client.applySettings(settings) }
    override suspend fun savePreset(preset: LlmPreset) = scoped { client.saveLlmPreset(preset) }
    override suspend fun deletePreset(name: String) = scoped { client.deleteLlmPreset(name) }
    override suspend fun listModels(endpoint: String, key: String) = scoped { client.fetchLlmModels(endpoint, key) }
    override suspend fun test(settings: TranslationSettings, text: String) = scoped { client.testTranslation(settings, text) }
    override fun language(settings: TranslationSettings) = settings.effectiveTargetLang()
    override fun host(settings: TranslationSettings) = settings.translationHost()
    override fun browserUrl(text: String, language: String) = TextTranslator.webTranslateUrl(text, language)
    override suspend fun translate(text: String, language: String, approved: TranslationSettings?) = scoped {
        client.translate(text, language, approved).getOrThrow()
    }

    override fun close() {
        http.dispatcher.cancelAll()
        http.connectionPool.evictAll()
    }
}
