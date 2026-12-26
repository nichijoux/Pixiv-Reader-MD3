package com.pixiv.reader.feature.follow.data

import com.pixiv.reader.shared.BrowseCatalog
import com.pixiv.reader.shared.window
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.sortedUsers
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.accepts
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.Query
import com.pixiv.reader.core.common.model.PageWindow
import com.pixiv.reader.core.common.config.FeedFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Instant

/** 插画与漫画共用作品 ID，小说使用独立命名空间。同一时刻保留源内顺序，插画在前。 */
fun <T> mergeFollowing(
    artwork: List<T>, books: List<T>, id: (T) -> Long, date: (T) -> String?,
): List<T> {
    // 相同时间可用不同偏移或小数位表示。排序前每条只解析一次，缺失时间稳定排在末尾。
    val rows = (artwork.distinctBy(id) + books.distinctBy(id)).map { it to date(it)?.let { value -> Instant.parseOrNull(value) } }
    return rows.sortedByDescending { it.second }.map { it.first }
}

enum class FollowSource(val type: FollowType) {
    ILLUST(FollowType.ILLUST), MANGA(FollowType.ILLUST), NOVEL(FollowType.NOVEL);

    fun belongsTo(tab: FollowType) = tab == FollowType.ALL || type == tab
}

data class FollowState<T>(
    val items: List<T> = emptyList(),
    val cursors: Map<FollowSource, String?> = emptyMap(),
    val failed: Set<FollowSource> = emptySet(),
    val busy: Boolean = false,
    val refreshing: Boolean = false,
) {
    val loaded get() = cursors.isNotEmpty()
    fun hasError(tab: FollowType) = failed.any { it.belongsTo(tab) }
    fun hasMore(tab: FollowType) = hasError(tab) || cursors.any { (source, cursor) ->
        source.belongsTo(tab) && cursor != null
    }
}

class FollowStream<T>(
    private val id: (T) -> Long,
    private val accepts: (T) -> Boolean,
    private val fetch: suspend (String?) -> Pair<List<T>, String?>,
) {
    internal var items = emptyList<T>()
        private set
    internal var cursor: String? = null
        private set
    internal var failed = false
        private set
    private var retryFirst = false
    private var visited = mutableSetOf<String>()
    private var keys = mutableSetOf<Long>()

    internal suspend fun read(first: Boolean): () -> Unit {
        val replace = first || retryFirst
        if (!replace && cursor == null) return {}
        val window = PageWindow(
            start = if (replace) null else cursor,
            visited = if (replace) emptySet() else visited,
            known = if (replace) emptySet() else keys,
            keyOf = id, accepts = accepts,
        )
        try {
            do {
                val (rows, next) = fetch(window.cursor)
                currentCoroutineContext().ensureActive()
            } while (window.append(rows, next))
            return {
                if (replace) {
                    visited = window.consumed
                    keys = window.keys
                    items = window.items
                } else {
                    visited.addAll(window.consumed)
                    keys.addAll(window.keys)
                    items += window.items
                }
                cursor = window.cursor
                failed = false
                retryFirst = false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return {
                failed = true
                retryFirst = replace
            }
        }
    }
}

/** 每个账号、作者和过滤条件持有独立实例。按来源并行读，失败不推进该来源的游标。 */
class FollowTimeline<A, N, T>(
    private val art: FollowStream<A>,
    private val books: FollowStream<N>,
    private val manga: FollowStream<A>? = null,
    private val merge: (List<A>, List<N>) -> List<T>,
) {
    private val streams = buildMap<FollowSource, FollowStream<*>> {
        put(FollowSource.ILLUST, art)
        if (manga != null) put(FollowSource.MANGA, manga)
        put(FollowSource.NOVEL, books)
    }
    private val mutable = MutableStateFlow(FollowState<T>())
    val state = mutable.asStateFlow()

    suspend fun load(tab: FollowType = FollowType.ALL, refresh: Boolean = false) {
        val before = mutable.value
        if (before.busy || before.loaded && !refresh && !before.hasMore(tab)) return
        val retry = !refresh && before.hasError(tab)
        mutable.value = before.copy(busy = true, refreshing = refresh)
        try {
            // 所有来源都返回后才提交，取消时连已返回的成功页也不能提前吃掉游标。
            val updates = coroutineScope {
                streams.mapNotNull { (source, stream) ->
                    if (before.loaded && !source.belongsTo(tab) || retry && source !in before.failed) null
                    else async { stream.read(!before.loaded || refresh) }
                }.awaitAll()
            }
            currentCoroutineContext().ensureActive()
            updates.forEach { it() }
            val images = if (manga == null) art.items else art.items + manga.items
            mutable.value = FollowState(
                items = merge(images, books.items),
                cursors = streams.mapValues { it.value.cursor },
                failed = streams.filterValues { it.failed }.keys,
            )
        } finally {
            if (mutable.value.busy) mutable.value = before
        }
    }
}

fun <T> List<T>.followRows(
    type: FollowType, author: Long?, isNovel: (T) -> Boolean, owner: (T) -> Long,
): List<T> = if (type == FollowType.ALL && author == null) this else filter { row ->
    (type == FollowType.ALL || (type == FollowType.NOVEL) == isNovel(row)) && (author == null || owner(row) == author)
}

class FollowAuthors<T>(
    private val launch: (suspend () -> Unit) -> Job,
    id: (T) -> Long?,
    private val fetch: suspend (privateOnly: Boolean, cursor: String?) -> PageBatch<T>,
    visible: ((FeedFilter, T) -> Boolean)? = null,
) {
    private val privateOnly = MutableStateFlow(false)
    val restricted = privateOnly.asStateFlow()
    private var rules = FeedFilter()
    private val page = PageController<T>(keyOf = id, accepts = visible?.let { test -> { test(rules, it) } })
    val state = page.state
    private var task: Job? = null

    fun select(filter: FeedFilter = rules) {
        if (filter != rules) {
            rules = filter
            reset()
        }
        if (page.needsInitialLoad()) more()
    }

    fun toggle() {
        privateOnly.value = !privateOnly.value
        reset()
        more()
    }

    private fun reset() {
        task?.cancel()
        task = null
        page.reset()
    }

    fun more() {
        if (task?.isActive == true) return
        val hidden = privateOnly.value
        task = launch {
            if (!state.value.hasPage) page.first({ fetch(hidden, null) }, { fetch(hidden, it) })
            else page.more()
        }
    }
}

fun FollowType.query(author: Long?): Query {
    val feed = when (this) {
        FollowType.ALL -> Feed.ALL_FOLLOWING
        FollowType.NOVEL -> if (author == null) Feed.NOVEL_FOLLOWING else Feed.USER_NOVELS
        FollowType.ILLUST -> if (author == null) Feed.FOLLOWING else Feed.USER_WORKS
    }
    return Query(feed, id = author ?: 0L)
}

fun <T> FollowSortMode.sortedAuthors(
    users: List<T>,
    work: (T) -> Work?,
    compareNames: (String, String) -> Int,
) = sortedUsers(users, { work(it)?.creator?.name.orEmpty() }, { work(it)?.date }, compareNames)

class Following<T : Any>(
    catalog: BrowseCatalog<T>,
    private val work: (T) -> Work,
    launch: (suspend () -> Unit) -> Job,
    authorLimit: Int,
    private val filterAuthors: Boolean = false,
) {
    private val list = Query(Feed.FOLLOWING_USERS)
    val authors = FollowAuthors<T>(
        launch, { work(it).id },
        fetch = { privateOnly, cursor -> catalog.fetch(list.copy(privateOnly = privateOnly), cursor).window() },
        visible = if (filterAuthors) ({ rules, item -> rules.accepts(list, work(item)) }) else null,
    )
    val rows = FollowRows(work)
    val session = FollowSession(launch, { author, rules -> rows.timeline(author, rules, catalog) }, authorLimit)

    fun select(rules: FeedFilter) {
        session.select(session.selectedUserId.value, rules)
        authors.select(if (filterAuthors) rules else FeedFilter())
    }

    fun creators(items: List<T>, mode: FollowSortMode, compareNames: (String, String) -> Int) =
        mode.sortedAuthors(items, work, compareNames).map { work(it).creator }
}

class FollowRows<T : Any>(private val work: (T) -> Work) {
    fun merge(illusts: List<T>, novels: List<T>) =
        mergeFollowing(illusts, novels, { work(it).id }, { work(it).date })

    fun filter(items: List<T>, type: FollowType, userId: Long?) =
        items.followRows(type, userId, { work(it).isNovel }, { work(it).creator.id })

    fun key(item: T) = work(item).key

    fun timeline(author: Long?, rules: FeedFilter, catalog: BrowseCatalog<T>) =
        timeline(author, rules) { query, cursor -> catalog.fetch(query, cursor).window() }

    /** 指定作者时读三个独立目录，长期未更新的作者不能从最近动态中筛出。 */
    fun timeline(
        author: Long?,
        rules: FeedFilter,
        fetch: suspend (Query, String?) -> PageBatch<T>,
    ): FollowTimeline<T, T, T> {
        fun stream(query: Query, novel: Boolean) = FollowStream<T>(
            { work(it).id },
            { item ->
                val entry = work(item)
                entry.id > 0L && (if (novel) entry.isNovel else entry.isImage) &&
                    (author == null || entry.creator.id == author) && rules.accepts(query, entry)
            },
        ) { cursor ->
            val page = fetch(query, cursor)
            page.rows.orEmpty().filterNotNull() to page.cursor
        }
        val art = FollowType.ILLUST.query(author)
        return FollowTimeline(
            stream(art, false), stream(FollowType.NOVEL.query(author), true),
            author?.let { stream(art.copy(contentType = "manga"), false) }, ::merge,
        )
    }
}

/** 一个登录窗口内的作者频道。总动态单独保留，筛选变化时旧作者和游标一起作废。 */
class FollowSession<A, N, T>(
    private val launch: (suspend () -> Unit) -> Job,
    private val create: (Long?, FeedFilter) -> FollowTimeline<A, N, T>,
    private val authorLimit: Int,
) {
    private val current = MutableStateFlow<FollowTimeline<A, N, T>?>(null)
    private val author = MutableStateFlow<Long?>(null)
    private val cache = linkedMapOf<Long?, FollowTimeline<A, N, T>>()
    private var rules: FeedFilter? = null
    private var loading: Job? = null
    val timeline = current.asStateFlow()
    val selectedUserId = author.asStateFlow()

    fun select(id: Long?, filter: FeedFilter? = rules) {
        if (filter != rules) {
            rules = filter
            cache.clear()
        } else if (id == author.value && current.value != null) return
        loading?.cancel()
        loading = null
        author.value = id
        if (filter == null) return
        val visible = cache.remove(id)?.takeUnless { it.state.value.busy } ?: create(id, filter)
        if (id == null || authorLimit > 0) cache[id] = visible
        if (cache.keys.count { it != null } > authorLimit) cache.remove(cache.keys.first { it != null })
        current.value = visible
        if (!visible.state.value.loaded) request(FollowType.ALL)
    }

    fun request(type: FollowType, refresh: Boolean = false) {
        val active = current.value ?: return
        if (loading?.isActive == true) return
        loading = launch { active.load(type, refresh) }
    }
}
