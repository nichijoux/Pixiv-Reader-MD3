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

/** 只包含会影响首屏及续页的偏好，按同一份规则筛选在线结果与离线快照。 */
data class FeedFilter(
    val content: ContentFilterConfig = ContentFilterConfig(),
    val mutedTags: Set<String> = emptySet(),
    val blockedUsers: Set<Long> = emptySet(),
    val language: NovelLanguageFilter = NovelLanguageFilter.ALL,
    val blockedWorks: Set<String> = emptySet(),
) {
    inline fun <T : Any> accepts(
        isR18: Boolean, isAi: Boolean, serverMuted: Boolean, author: Long?,
        tags: List<T?>, tagName: (T) -> String?,
    ): Boolean = !serverMuted && content.acceptsWork(isR18, isAi) &&
        author !in blockedUsers && (mutedTags.isEmpty() || tags.none { it != null && tagName(it)?.trim()?.lowercase() in mutedTags })
}
