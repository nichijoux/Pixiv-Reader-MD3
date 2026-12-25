package com.pixiv.reader.feature.follow.data

import com.pixiv.reader.core.common.model.PageWindow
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
