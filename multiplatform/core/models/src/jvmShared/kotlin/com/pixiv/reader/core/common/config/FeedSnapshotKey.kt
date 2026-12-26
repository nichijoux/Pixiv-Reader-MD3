package com.pixiv.reader.core.common.config

import com.google.gson.Gson
import com.pixiv.reader.shared.Page
import java.lang.reflect.Type
import kotlinx.coroutines.CancellationException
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

// Room 把游标单列保存，JDBC 旧库把它放在 Page 内。两者按同一规则替换和校验首屏。
class FeedSnapshot<T>(
    val base: String,
    val rules: FeedFilter?,
    private val type: Type,
    private val pageEnvelope: Boolean = false,
) {
    val name = rules.snapshotName(base)

    fun encode(page: Page<T>): String? = when {
        page.items.isEmpty() -> null
        pageEnvelope -> gson.toJson(page, type)
        else -> gson.toJson(page.items, type)
    }

    fun decode(json: String, cursor: String? = null): Page<T> {
        val page = if (pageEnvelope) gson.fromJson<Page<T>>(json, type)
            else Page(gson.fromJson<List<T>>(json, type).orEmpty(), cursor)
        val items: List<T?>? = page.items
        val rows = items.orEmpty().filterNotNull()
        require(rows.isNotEmpty())
        return page.copy(items = rows)
    }

    inline fun restore(
        read: (String) -> Pair<String, String?>?,
        onDamaged: (name: String, raw: String) -> Unit,
    ): Page<T>? {
        val (raw, cursor) = read(name) ?: return null
        return try {
            decode(raw, cursor)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            try {
                onDamaged(name, raw)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // 自愈失败也要继续联网拉取。
            }
            null
        }
    }

    inline fun save(page: Page<T>, commit: (key: String, payload: String?) -> Unit) {
        val payload = encode(page)
        if (payload != null || rules != null) commit(name, payload)
    }

    private companion object {
        val gson = Gson()
    }
}
