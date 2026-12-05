package com.pixiv.reader.core.common.filter

/**
 * 评论区垃圾评论与自定义规则过滤引擎：
 * - [filterSpam] 开启时命中常见外链引流/广告关键词/超长重复字符刷屏；
 * - [customRules] 支持普通关键词（忽略大小写）及 `/pattern/` 正则语法（非法正则自动降级纯文本，绝不抛错）。
 */
object CommentSpamFilter {

    private val SPAM_LINK_REGEX = Regex(
        """(?:https?://|t\.me/|discord\.gg/|line\.me/|bit\.ly/|tinyurl\.com/)""",
        RegexOption.IGNORE_CASE,
    )

    private val SPAM_KEYWORDS = listOf(
        "加微信", "加微", "薇信", "加v", "加q", "扣扣", "免费领取", "私聊领取",
        "刷粉", "代充", "菠菜", "博彩", "兼职日结", "裸聊", "同城约",
        "free nitro", "check my bio", "click my profile", "crypto giveaway",
    )

    // 同一可见字符连续重复 18 次以上视为刷屏
    private val REPEATED_CHAR_REGEX = Regex("""(\S)\1{17,}""")

    fun shouldFilter(
        text: String?,
        filterSpam: Boolean,
        customRules: List<String>,
    ): Boolean = compile(filterSpam, customRules)(text)

    /** 同一规则快照复用匹配器，避免逐条评论重复编译正则。 */
    fun compile(filterSpam: Boolean, customRules: List<String>): (String?) -> Boolean {
        val rules = customRules.mapNotNull { raw ->
            val rule = raw.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val regex = if (rule.length >= 3 && rule.startsWith("/") && rule.endsWith("/")) {
                runCatching { Regex(rule.substring(1, rule.length - 1), RegexOption.IGNORE_CASE) }.getOrNull()
            } else {
                null
            }
            return@mapNotNull { content: String ->
                regex?.containsMatchIn(content) ?: content.contains(rule, ignoreCase = true)
            }
        }
        return { text ->
            val content = text?.trim().orEmpty()
            content.isNotEmpty() &&
                ((filterSpam && matchesBuiltInSpam(content)) || rules.any { it(content) })
        }
    }

    private fun matchesBuiltInSpam(content: String): Boolean {
        if (SPAM_LINK_REGEX.containsMatchIn(content)) return true
        if (REPEATED_CHAR_REGEX.containsMatchIn(content)) return true
        val lower = content.lowercase()
        return SPAM_KEYWORDS.any { it in lower }
    }
}
