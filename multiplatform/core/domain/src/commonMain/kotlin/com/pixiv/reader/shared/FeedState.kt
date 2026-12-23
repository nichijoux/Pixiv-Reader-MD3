package com.pixiv.reader.shared

import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.config.matchesNovel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class FeedState(
    val items: List<Work> = emptyList(),
    val cursor: String? = null,
    val busy: Boolean = false,
    val error: Boolean = false,
    val loaded: Boolean = false,
    val ranks: Map<String, Int> = emptyMap(),
    val rankCount: Int = 0,
    val series: Work? = null,
)

/** 每个页签独立持有，旧请求不能清掉新代次的加载标记。由 UI 调度器串行调用。 */
class FeedController(
    private val query: Query,
    private val catalog: Catalog,
    private val library: Library,
    private val filter: ContentFilterConfig,
    private val mutedTags: Set<String> = emptySet(),
    private val blockedUsers: Set<Long> = emptySet(),
    private val language: NovelLanguageFilter = NovelLanguageFilter.ALL,
) {
    private val local = query.feed == Feed.LATER || query.feed == Feed.HISTORY
    private val cache = query.feed in setOf(Feed.HOME, Feed.MANGA, Feed.NOVELS, Feed.FOLLOWING)
    private val mutable = MutableStateFlow(FeedState())
    val state = mutable.asStateFlow()
    private var generation = 0L
    private val snapshotLock = Mutex()
    private var usedCursors = emptySet<String>()

    private fun visible(work: Work) = work.visible(filter) && work.creator.id !in blockedUsers &&
        (query.feed != Feed.HOME || query.contentType.isBlank() || query.contentType == work.kind.name.lowercase()) &&
        (query.feed != Feed.NOVELS || language.matchesNovel(work.language, work.title, work.caption)) &&
        work.tags.none { it.lowercase() in mutedTags }

    fun update(work: Work) {
        mutable.value = mutable.value.copy(items = mutable.value.items.map {
            if (it.key == work.key) work else it
        })
    }

    suspend fun load(more: Boolean = false) {
        val old = mutable.value
        if (more && (old.busy || old.cursor == null)) return
        val request = ++generation
        mutable.value = old.copy(busy = true, error = false)
        try {
            if (!old.loaded && cache) {
                try {
                    val snapshot = snapshotLock.withLock { library.restore(query) }
                    if (request != generation) return
                    if (snapshot != null) mutable.value = FeedState(
                        snapshot.items.filter { visible(it) }.distinctBy { it.key },
                        snapshot.cursor, busy = true, loaded = true,
                    )
                } catch (e: CancellationException) { throw e } catch (_: Exception) {
                    // 坏快照不影响在线首屏。
                }
            }
            val result = if (more) old.items.toMutableList() else mutableListOf()
            val seen = result.mapTo(mutableSetOf()) { it.key }
            val ranks = if (more) old.ranks.toMutableMap() else mutableMapOf()
            var rankCount = if (more) old.rankCount else 0
            var heading = if (more) old.series else null
            val visited = if (more) usedCursors.toMutableSet() else mutableSetOf()
            var cursor = if (more) old.cursor else null
            var fills = 0
            do {
                cursor?.let { visited += it }
                val page = if (local) library.list(query, cursor) else catalog.fetch(query, cursor)
                if (request != generation) return
                if (heading == null) heading = page.series?.takeIf(::visible)
                val before = result.size
                page.items.forEach { item ->
                    // 排行榜的序号取服务端位置，不因本地屏蔽或翻页而重排。
                    if (query.feed in rankingFeeds) rankCount++
                    if (visible(item) && seen.add(item.key)) {
                        if (query.feed in rankingFeeds) ranks[item.key] = rankCount
                        result.add(item)
                    }
                }
                cursor = page.cursor?.takeIf { it.isNotBlank() && it !in visited }
                if (result.size > before) break
            } while (cursor != null && ++fills < 4)
            if (request != generation) return
            if (query.feed == Feed.ALL_FOLLOWING) result.sortByDescending { it.date }
            usedCursors = visited
            mutable.value = FeedState(result.toList(), cursor, loaded = true, ranks = ranks, rankCount = rankCount, series = heading)
            if (cache && !more && result.isNotEmpty()) {
                try {
                    snapshotLock.withLock {
                        if (request == generation) library.snapshot(query, Page(result, cursor))
                    }
                } catch (e: CancellationException) { throw e } catch (_: Exception) {
                    // 缓存失败时继续展示网络结果。
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (request == generation) mutable.value = mutable.value.copy(error = true, loaded = true)
        } finally {
            if (request == generation) mutable.value = mutable.value.copy(busy = false)
        }
    }
}
