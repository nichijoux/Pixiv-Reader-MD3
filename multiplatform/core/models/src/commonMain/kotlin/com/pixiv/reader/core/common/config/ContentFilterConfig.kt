package com.pixiv.reader.core.common.config

/** 全局内容过滤配置（安全模式隐藏 R-18、过滤 AI 生成作品）。 */
data class ContentFilterConfig(
    val hideR18: Boolean = false,
    val hideAi: Boolean = false,
) {
    val isActive: Boolean get() = hideR18 || hideAi

    fun acceptsWork(isR18: Boolean, isAi: Boolean): Boolean {
        if (hideR18 && isR18) return false
        if (hideAi && isAi) return false
        return true
    }
}

/** 名称和标签保留原始大小写，只有匹配时使用规范化形式。 */
data class LocalFilters(
    val works: Set<String> = emptySet(),
    val users: Map<Long, String> = emptyMap(),
    val tags: List<String> = emptyList(),
    val commentRules: List<String> = emptyList(),
) {
    fun withUserBlock(id: Long, name: String, enabled: Boolean): LocalFilters = when {
        id <= 0 || enabled == (id in users) -> this
        !enabled -> copy(users = users - id)
        else -> copy(users = users + (id to name.replace('\n', ' ').replace('\r', ' ').trim()))
    }
}

inline fun <T> matchesBlock(
    serverMuted: Boolean, workKey: String?, author: Long?, tags: List<T>,
    works: Set<String>, users: Collection<Long>, muted: Collection<String>,
    normalized: Boolean, tagName: (T) -> String?,
): Boolean = serverMuted || (workKey != null && workKey in works) ||
    (author != null && author > 0L && author in users) ||
    (muted.isNotEmpty() && tags.any { item ->
        val name = tagName(item)?.trim()?.lowercase()
        !name.isNullOrEmpty() && if (normalized) name in muted else muted.any { it.trim().lowercase() == name }
    })

/** 只包含会影响首屏及续页的偏好，按同一份规则筛选在线结果与离线快照。 */
data class FeedFilter(
    val content: ContentFilterConfig = ContentFilterConfig(),
    val mutedTags: Set<String> = emptySet(),
    val blockedUsers: Set<Long> = emptySet(),
    val language: NovelLanguageFilter = NovelLanguageFilter.ALL,
    val blockedWorks: Set<String> = emptySet(),
) {
    companion object {
        fun normalizedTags(tags: Sequence<String?>): Set<String> = buildSet {
            tags.forEach { tag -> tag?.trim()?.takeIf(String::isNotEmpty)?.let { add(it.lowercase()) } }
        }
    }

    fun withoutNovelLanguage(): FeedFilter =
        if (language == NovelLanguageFilter.ALL) this else copy(language = NovelLanguageFilter.ALL)

    inline fun <T : Any> accepts(
        isR18: Boolean, isAi: Boolean, serverMuted: Boolean, author: Long?,
        tags: List<T?>, tagName: (T) -> String?,
    ): Boolean = content.acceptsWork(isR18, isAi) &&
        !matchesBlock(serverMuted, null, author, tags, blockedWorks, blockedUsers, mutedTags, true) {
            if (it == null) null else tagName(it)
        }
}
