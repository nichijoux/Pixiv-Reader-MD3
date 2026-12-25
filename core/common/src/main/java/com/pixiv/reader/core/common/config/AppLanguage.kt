package com.pixiv.reader.core.common.config

import java.util.Locale

/** [AppLanguage.SYSTEM] 返回 null，表示沿用系统 Locale 不强制覆盖。 */
fun localeFor(appLanguage: String): Locale? = when (appLanguage) {
    AppLanguage.ZH -> Locale.forLanguageTag("zh")
    AppLanguage.ZH_TW -> Locale.forLanguageTag("zh-TW")
    AppLanguage.EN -> Locale.forLanguageTag("en")
    AppLanguage.JA -> Locale.JAPANESE
    else -> null
}

/** 映射为 pixiv 接口的 accept-language / lang 值，未匹配回退 en。 */
fun pixivLanguageCode(locale: Locale): String = AppLanguage.requestCode(locale.toLanguageTag())
