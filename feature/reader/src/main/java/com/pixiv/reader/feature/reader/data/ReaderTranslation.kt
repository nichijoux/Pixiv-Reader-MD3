package com.pixiv.reader.feature.reader.data

import com.pixiv.reader.core.network.translate.TextTranslator
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.translate.effectiveTargetLang

/** 显式使用用户同意的配置快照；不让小说正文进入简介翻译的全局 LRU。 */
internal suspend fun translateReaderText(
    text: String,
    translator: TextTranslator,
    settings: TranslationSettings,
    targetLang: String = settings.effectiveTargetLang(),
): String = translateReaderChunks(text, settings.providerEnum) { chunk ->
    translator.translate(chunk, targetLang = targetLang, overrideSettings = settings).getOrThrow()
}
