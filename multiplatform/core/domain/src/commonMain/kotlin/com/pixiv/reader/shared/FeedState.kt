package com.pixiv.reader.shared

import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.config.matchesNovel
import com.pixiv.reader.core.common.model.PageWindow
import com.pixiv.reader.core.common.model.shouldLoadFeed
import com.pixiv.reader.feature.follow.data.FollowStream
import com.pixiv.reader.feature.follow.data.FollowTimeline
import com.pixiv.reader.feature.follow.data.mergeFollowing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

fun Preferences.feedFilter(query: Query) = FeedFilter(
    content = ContentFilterConfig(hideAdult, hideAi),
    mutedTags = mutedTags.mapTo(mutableSetOf()) { it.trim().lowercase() },
    blockedUsers = blockedUsers.toSet(),
    language = NovelLanguageFilter.from(novelDefaultLanguage),
    blockedWorks = blockedWorks,
).let { rules ->
    when (query.feed) {
        Feed.NOVELS -> NovelChannel.RECOMMEND.filter(rules)
        Feed.NOVEL_FOLLOWING -> NovelChannel.FOLLOW.filter(rules)
        Feed.WATCH_NOVELS -> NovelChannel.WATCHLIST.filter(rules)
        else -> rules.withoutNovelLanguage()
    }
}

fun FeedFilter.accepts(query: Query, work: Work): Boolean =
    accepts(work.adult, work.ai, work.muted, work.creator.id, work.tags) { it } &&
        (query.feed != Feed.HOME || query.contentType.isBlank() || query.contentType == work.kind.name.lowercase()) &&
        (query.feed != Feed.NOVELS || language.matchesNovel(work.language, work.title, work.caption))

fun Catalog.following(author: Long, rules: FeedFilter): FollowTimeline<Work, Work, Work> {
    fun stream(query: Query, novel: Boolean) = FollowStream<Work>(
        Work::id, { work ->
            work.id > 0 && (if (novel) work.isNovel else work.isImage) &&
                (author == 0L || work.creator.id == author) && rules.accepts(query, work)
        },
    ) { cursor -> fetch(query, cursor).let { it.items to it.cursor } }

    return FollowTimeline(
        art = stream(if (author == 0L) Query(Feed.FOLLOWING) else Query(Feed.USER_WORKS, id = author), false),
        books = stream(if (author == 0L) Query(Feed.NOVEL_FOLLOWING) else Query(Feed.USER_NOVELS, id = author), true),
        manga = if (author == 0L) null else stream(Query(Feed.USER_WORKS, id = author, contentType = "manga"), false),
    ) { artwork, novels -> mergeFollowing(artwork, novels, Work::id, Work::date) }
}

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
    private val rules: FeedFilter,
) {
    constructor(
        query: Query, catalog: Catalog, library: Library, filter: ContentFilterConfig,
        mutedTags: Set<String> = emptySet(), blockedUsers: Set<Long> = emptySet(),
        language: NovelLanguageFilter = NovelLanguageFilter.ALL,
    ) : this(query, catalog, library, FeedFilter(filter, mutedTags, blockedUsers, language))

    private val local = query.feed == Feed.LATER || query.feed == Feed.HISTORY
    private val cache = query.feed in setOf(Feed.HOME, Feed.MANGA, Feed.NOVELS, Feed.FOLLOWING)
    private val mutable = MutableStateFlow(FeedState())
    val state = mutable.asStateFlow()
    private var generation = 0L
    private val snapshotLock = Mutex()
    private var pendingSave: Job? = null
    private var invalidated = false
    private var stale = false
    private var usedCursors = mutableSetOf<String>()
    private var known = mutableSetOf<String>()

    private fun visible(work: Work) = rules.accepts(query, work)

    fun invalidate() {
        invalidated = true
        generation++
        pendingSave?.cancel()
        mutable.value = FeedState()
        usedCursors.clear()
        known.clear()
    }

    fun update(work: Work) {
        mutable.value = mutable.value.copy(items = mutable.value.items.map {
            if (it.key == work.key) work else it
        })
    }

    suspend fun select(selected: Boolean, refresh: Boolean = false) {
        val page = mutable.value
        if (shouldLoadFeed(page.loaded, page.busy, selected, refresh, stale,
                failedInitial = page.error && page.items.isEmpty() && page.cursor == null)) load()
    }

    suspend fun load(more: Boolean = false) {
        if (invalidated) return
        val old = mutable.value
        if (more && (old.busy || old.cursor == null)) return
        val request = ++generation
        mutable.value = old.copy(busy = true, error = false)
        try {
            if (!old.loaded && cache) {
                try {
                    val snapshot = snapshotLock.withLock { library.restore(query, rules) }
                    currentCoroutineContext().ensureActive()
                    if (request != generation) return
                    if (snapshot != null) {
                        val cached = PageWindow(keyOf = Work::key, accepts = ::visible)
                        cached.append(snapshot.items.filterNotNull(), snapshot.cursor)
                        known = cached.keys
                        stale = true
                        usedCursors.clear()
                        mutable.value = FeedState(cached.items, cached.cursor, busy = true, loaded = true)
                    }
                } catch (e: CancellationException) { throw e } catch (_: Exception) {
                    // 坏快照不影响在线首屏。
                }
                if (request != generation) return
            }
            val ranked = query.feed in rankingFeeds
            val rankOffset = if (more) old.rankCount else 0
            val window = PageWindow(
                start = if (more) old.cursor else null,
                visited = if (more) usedCursors else emptySet(),
                known = if (more) known else emptySet(),
                keyOf = Work::key, accepts = ::visible, rankOffset = rankOffset.takeIf { ranked },
            )
            var heading = if (more) old.series else null
            do {
                val page = if (local) library.list(query, window.cursor) else catalog.fetch(query, window.cursor)
                currentCoroutineContext().ensureActive()
                if (request != generation) return
                if (heading == null) heading = page.series?.takeIf(::visible)
            } while (window.append(page.rankSlots ?: page.items, page.cursor))
            val ranks = if (!ranked) emptyMap() else buildMap {
                if (more) putAll(old.ranks)
                window.items.forEachIndexed { index, item -> put(item.key, window.ranks[index]) }
            }
            val result = if (more) mutable.value.items + window.items else window.items
            if (more) {
                usedCursors.addAll(window.consumed)
                known.addAll(window.keys)
            } else {
                usedCursors = window.consumed
                known = window.keys
                stale = false
            }
            mutable.value = FeedState(result, window.cursor, loaded = true, ranks = ranks,
                rankCount = if (ranked) rankOffset + window.rawCount else 0, series = heading)
            if (cache && !more) {
                try {
                    snapshotLock.withLock {
                        if (request != generation) return@withLock
                        // 规则切换还要取消已进入写盘队列的旧操作，避免清掉新控制器的快照。
                        try {
                            coroutineScope {
                                pendingSave = launch { library.snapshot(query, Page(result, window.cursor), rules) }
                            }
                        } finally {
                            pendingSave = null
                        }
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
