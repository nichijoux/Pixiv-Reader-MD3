package com.pixiv.reader.core.common.config

/**
 * 优先接口 `language` 字段（app-api 可能缺省），缺失时用「是否含假名」启发式：
 * 日文正文几乎必含假名而中文不含，无 CJK 字符的其它语种作品不落入中/日筛选。
 */
fun NovelLanguageFilter.matchesNovel(language: String?, title: String?, caption: String?): Boolean {
    if (this == NovelLanguageFilter.ALL) return true
    language?.lowercase()?.let { lang ->
        return when (this) {
            NovelLanguageFilter.ALL -> true
            NovelLanguageFilter.CHINESE -> lang.startsWith("zh")
            NovelLanguageFilter.JAPANESE -> lang.startsWith("ja")
        }
    }
    val text = title.orEmpty() + caption.orEmpty()
    val hasKana = text.any { ch ->
        val code = ch.code
        code in 0x3040..0x309F || code in 0x30A0..0x30FF ||
                code in 0x31F0..0x31FF || code in 0xFF66..0xFF9D
    }
    val hasHanzi = text.any { it.code in 0x3400..0x4DBF || it.code in 0x4E00..0x9FFF }
    return when (this) {
        NovelLanguageFilter.ALL -> true
        NovelLanguageFilter.JAPANESE -> hasKana
        NovelLanguageFilter.CHINESE -> hasHanzi && !hasKana
    }
}
