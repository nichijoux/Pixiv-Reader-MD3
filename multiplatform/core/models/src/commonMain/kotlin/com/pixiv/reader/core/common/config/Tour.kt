package com.pixiv.reader.core.common.config

/** key 沿用桌面偏好中的值，单独保存每个账号的已看记录。 */
enum class Tour(val key: String) {
    MAIN("main"), ILLUST("illust"), NOVEL("novel"), VIEWER("viewer"), READER("reader");

    fun visible(seen: Set<String>, signedIn: Boolean = true): Boolean {
        if (key in seen) return false
        return when (this) {
            MAIN -> signedIn
            ILLUST, NOVEL -> signedIn && MAIN.key in seen
            READER, VIEWER -> true
        }
    }

    fun complete(seen: Set<String>) = seen + key

    companion object {
        private val known = entries.mapTo(mutableSetOf()) { it.key }
        fun replay(seen: Set<String>) = seen - known
    }
}
