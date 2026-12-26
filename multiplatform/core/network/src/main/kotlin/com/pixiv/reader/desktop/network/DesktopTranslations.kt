package com.pixiv.reader.desktop.network

import com.pixiv.api.network.PixivNetwork
import com.pixiv.reader.core.network.translate.*
import com.pixiv.reader.shared.Translations

/** 单账号翻译服务。与站点请求完全分开，既不使用站点 Cookie，也不把翻译密钥放入普通配置或备份。 */
internal class DesktopTranslations private constructor(
    private val client: TextTranslator,
) : Translations by client.client, AutoCloseable {
    constructor(uid: Long, store: AccountStore, network: PixivNetwork, current: () -> Boolean) : this(TextTranslator(
        initialSettings = TranslationSettings.fromJson(store.translation(uid)),
        persistSettings = {
            check(current())
            if (uid > 0) store.saveTranslation(uid, TranslationSettings.toJson(it))
        },
        resolveProxy = { network.proxy },
        baseClient = TextTranslator.httpClient(current), nowMs = System::currentTimeMillis,
        connection = { if (current()) 0L else null },
    ))

    override fun close() = client.cancelRequests()
}
