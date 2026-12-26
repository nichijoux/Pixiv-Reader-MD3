package com.pixiv.reader.core.common.config

import java.security.MessageDigest

// 账号和查询由宿主隔离。集合顺序不影响命中，长度前缀防止含分隔符的标签与多条规则混淆。
fun FeedFilter.snapshotKey(): String {
    val rules = buildString {
        append("v1|").append(content.hideR18).append('|').append(content.hideAi).append('|').append(language.value)
        append('|').append(blockedUsers.sorted().joinToString(","))
        for (values in listOf(mutedTags, blockedWorks)) {
            append('|')
            for (value in values.sorted()) append(value.length).append(':').append(value)
        }
    }
    return MessageDigest.getInstance("SHA-256").digest(rules.toByteArray()).toHexString()
}

fun FeedFilter?.snapshotName(base: String): String = if (this == null) base else "$base:${snapshotKey()}"

inline fun <T> FeedFilter.snapshotRows(
    items: List<T>,
    blockedKey: (T) -> String,
    accepts: (T) -> Boolean,
): List<T> = items.filter { accepts(it) && (blockedWorks.isEmpty() || blockedKey(it) !in blockedWorks) }
