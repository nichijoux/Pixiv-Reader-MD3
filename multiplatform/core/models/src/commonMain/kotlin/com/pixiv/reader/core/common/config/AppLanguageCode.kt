package com.pixiv.reader.core.common.config

object AppLanguage {
    const val SYSTEM = "system"
    const val ZH = "zh"
    const val ZH_TW = "zh-TW"
    const val EN = "en"
    const val JA = "ja"

    fun from(raw: String?): String = when (raw) {
        ZH, ZH_TW, JA, EN -> raw
        else -> SYSTEM
    }

    fun explicitTag(language: String?): String? = from(language).takeUnless { it == SYSTEM }

    fun requestCode(localeTag: String): String {
        val tags = localeTag.split('-', '_')
        return when (tags.first().lowercase()) {
            ZH -> if (tags.any { it.equals("Hant", true) || it.equals("TW", true) ||
                    it.equals("HK", true) || it.equals("MO", true) }) ZH_TW else "zh-CN"
            JA -> JA
            else -> EN
        }
    }
}
