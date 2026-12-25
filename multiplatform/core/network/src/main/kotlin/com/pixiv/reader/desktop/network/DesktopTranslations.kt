package com.pixiv.reader.desktop.network

import com.pixiv.api.network.PixivNetwork
import com.pixiv.reader.core.network.translate.*
import com.pixiv.reader.shared.Translations
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 单账号翻译服务。与站点请求完全分开，既不使用站点 Cookie，也不把翻译密钥放入普通配置或备份。 */
internal class DesktopTranslations(
    private val uid: Long,
    private val store: AccountStore,
    network: PixivNetwork,
    private val current: () -> Boolean,
) : Translations, AutoCloseable {
    private val client = TextTranslator(
        initialSettings = TranslationSettings.fromJson(store.translation(uid)),
        persistSettings = {
            check(current())
            if (uid > 0) store.saveTranslation(uid, TranslationSettings.toJson(it))
        },
        resolveProxy = { network.proxy },
        baseClient = TextTranslator.httpClient(current), nowMs = System::currentTimeMillis,
        connection = { if (current()) 0L else null },
    )
    override val settings = client.settings

    override suspend fun save(settings: TranslationSettings) = withContext(Dispatchers.IO) { client.applySettings(settings) }
    override suspend fun savePreset(preset: LlmPreset) = withContext(Dispatchers.IO) { client.saveLlmPreset(preset) }
    override suspend fun deletePreset(name: String) = withContext(Dispatchers.IO) { client.deleteLlmPreset(name) }
    override suspend fun listModels(endpoint: String, key: String) = client.fetchLlmModels(endpoint, key)
    override suspend fun test(settings: TranslationSettings, text: String) = client.testTranslation(settings, text)
    override fun language(settings: TranslationSettings) = settings.effectiveTargetLang()
    override fun host(settings: TranslationSettings) = settings.translationHost()
    override fun browserUrl(text: String, language: String) = TextTranslator.webTranslateUrl(text, language)
    override suspend fun translate(text: String, language: String, approved: TranslationSettings?) =
        client.translate(text, language, approved).getOrThrow()

    override fun close() = client.cancelRequests()
}
