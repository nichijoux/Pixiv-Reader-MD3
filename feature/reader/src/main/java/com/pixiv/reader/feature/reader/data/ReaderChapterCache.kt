package com.pixiv.reader.feature.reader.data

import com.pixiv.reader.core.network.novel.LoadedNovel
import com.pixiv.api.auth.SessionManager
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.novel.util.ChapterCache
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

    val chapters = ChapterCache<LoadedNovel>(6)
    private val directories = ChapterCache<List<Novel>>(6)

    fun getToc(seriesId: Long): List<Novel>? = directories[seriesId]

    fun putToc(seriesId: Long, novels: List<Novel>) {
        if (novels.isNotEmpty()) directories.put(seriesId, novels)
    }
}
