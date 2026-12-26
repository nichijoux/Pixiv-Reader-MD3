package com.pixiv.reader.core.common.model

/** 分类用首个名称写入，旧漫画和动图仍按原键读回。 */
enum class StoredCategory(val types: List<String>) {
    ILLUST(listOf("illust", "manga", "ugoira")),
    NOVEL(listOf("novel")),
    USER(listOf("user"));

    val type get() = types.first()

    companion object {
        fun find(type: String): StoredCategory? = entries.firstOrNull { type in it.types }
        fun aliases(type: String) = find(type)?.types ?: listOf(type)
    }
}

data class StoredPayload(val id: Long, val title: String?, val cover: String?, val json: String?)

fun searchTerm(word: String?) = word?.trim()?.takeIf { it.isNotEmpty() }

// 清理快照按时间、行号降序排列。现存记录即使设备时钟回拨也应优先，恢复时按原顺序插入。
fun <T, K> List<T>.missingRecords(present: Collection<K>, key: (T) -> K): List<T> {
    val seen = present.toMutableSet()
    return filter { seen.add(key(it)) }.asReversed()
}
