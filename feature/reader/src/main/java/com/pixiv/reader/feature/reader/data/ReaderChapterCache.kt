package com.pixiv.reader.feature.reader.data

import com.pixiv.api.auth.SessionManager
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.novel.model.NovelDocument
import java.util.LinkedHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReaderSessionCaches internal constructor(private val generation: () -> Long) {
    @Inject constructor(session: SessionManager) : this({ session.snapshot().generation })

    private var cache: ReaderChapterCache? = null

    // 阅读器固定持有创建时的缓存，旧预加载即使晚到也只能写回旧对象。
    @Synchronized
    fun current(): ReaderChapterCache {
        val id = generation()
        return cache?.takeIf { it.generation == id } ?: ReaderChapterCache(id).also { cache = it }
    }
}

class ReaderChapterCache internal constructor(internal val generation: Long) {

    data class Entry(val novel: Novel, val document: NovelDocument)

    private val chapterCache = object : LinkedHashMap<Long, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<Long, Entry>?,
        ): Boolean = size > MAX_CHAPTERS
    }

    private val tocCache = object : LinkedHashMap<Long, List<Novel>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, List<Novel>>?) =
            size > MAX_SERIES
    }

    @Synchronized
    fun getChapter(novelId: Long): Entry? = chapterCache[novelId]

    @Synchronized
    fun putChapter(novelId: Long, entry: Entry) {
        chapterCache[novelId] = entry
    }

    @Synchronized
    fun getToc(seriesId: Long): List<Novel>? = tocCache[seriesId]

    @Synchronized
    fun putToc(seriesId: Long, novels: List<Novel>) {
        if (novels.isNotEmpty()) tocCache[seriesId] = novels
    }

    private companion object {
        const val MAX_CHAPTERS = 6
        const val MAX_SERIES = 6
    }
}
