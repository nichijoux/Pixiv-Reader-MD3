package com.pixiv.reader.core.detail.state

import com.pixiv.reader.shared.Page
import com.pixiv.reader.core.network.novel.acceptsVolume
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.model.MAX_FILTERED_PAGE_FILLS
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.common.model.optional
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.model.detailPages
import com.pixiv.reader.shared.Work
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DetailSeries(
    val watching: Boolean?,
    val preview: List<Work> = emptyList(),
    val cursor: String? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
) {
    val hasMore get() = cursor != null || failed

    fun visible(rules: FeedFilter) = preview.filter { book ->
        book.isNovel && rules.acceptsVolume(book)
    }
}

fun Page<Work>.seriesPreview(novel: Boolean) =
    if (novel) DetailSeries(watched, items, cursor) else DetailSeries(watched)

data class DetailSnapshot<T : Any>(
    val id: Long,
    val type: String,
    val source: T? = null,
    val work: Work? = null,
    val loading: Boolean = true,
    val error: Exception? = null,
    val pages: List<IllustPageInfo> = emptyList(),
    val percentage: Int? = null,
    val series: DetailSeries? = null,
)

class RelatedWorks<T : Any>(
    private val scope: CoroutineScope,
    private val idOf: (T) -> Long,
    private val accepts: (FeedFilter, T) -> Boolean,
    private val fetch: suspend (Long, String?) -> PageBatch<T>,
) {
    private var id = 0L
    private var filter = FeedFilter()
    private var request: Job? = null
    private val pages = PageController<T>(keyOf = idOf, accepts = {
        val key = idOf(it)
        key > 0 && key != id && accepts(filter, it)
    })
    val state = pages.state

    fun select(target: Long, rules: FeedFilter = filter) {
        if (id == target && rules == filter) return
        id = target
        filter = rules
        request?.cancel()
        pages.reset()
        if (target > 0) retry()
    }

    fun filter(rules: FeedFilter) = select(id, rules)

    fun retry() {
        val target = id
        if (target <= 0 || state.value.busy) return
        if (state.value.hasPage && state.value.error != null) return more()
        request = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            pages.first({ fetch(target, null) }, { fetch(target, it) })
        }
    }

    fun more() {
        if (!state.value.busy && state.value.cursor != null) {
            request = scope.launch(start = CoroutineStart.UNDISPATCHED) { pages.more() }
        }
    }
}

/** 页面和右栏复用同一目标代次。附属任务随本次请求取消，已展示作品的历史记录独立完成。 */
class DetailController<T : Any>(
    private val scope: CoroutineScope,
    initialId: Long,
    initialType: String,
    private val fetch: suspend (Long) -> T?,
    private val project: (T) -> Work,
    private val rememberVisit: suspend (T) -> Unit,
    private val loadSeries: (suspend (Work, Long, String?) -> DetailSeries)? = null,
    private val progress: (suspend (Long) -> Int?)? = null,
    private val sizes: (suspend (Long, List<IllustPageInfo>) -> List<IllustPageInfo>)? = null,
    val related: RelatedWorks<T>? = null,
    private val bind: (Work?) -> Unit = {},
    private val allowExtras: (Work) -> Boolean = { true },
    private val extras: suspend CoroutineScope.(Work, Boolean) -> Unit = { _, _ -> },
    private val cacheLimit: Int = 0,
) {
    private val selection = DetailSelection(initialId, initialType)
    private val mutable = MutableStateFlow(DetailSnapshot<T>(initialId, initialType))
    val state = mutable.asStateFlow()
    private var request: Job? = null
    private var seriesRequest: Job? = null
    private val seriesCursors = mutableSetOf<String>()
    private val cache = linkedMapOf<Pair<String, Long>, DetailSnapshot<T>>()

    fun currentCheck() = selection.currentCheck()
    fun cached(id: Long): T? = cache[state.value.type to id]?.source

    fun switchTo(id: Long, type: String = state.value.type) {
        if (!selection.switchTo(id, type)) return
        request?.cancel()
        related?.select(0)
        mutable.value = DetailSnapshot(id, type)
        bind(null)
        start(cache.remove(type to id))
    }

    fun reload() {
        if (state.value.id <= 0) return
        request?.cancel()
        related?.select(0)
        mutable.value = state.value.copy(loading = true, error = null)
        start(null)
    }

    private fun store(snapshot: DetailSnapshot<T>) {
        mutable.value = snapshot
        if (cacheLimit <= 0 || snapshot.source == null) return
        val key = snapshot.type to snapshot.id
        cache.remove(key)
        cache[key] = snapshot
        if (cache.size > cacheLimit) cache.remove(cache.keys.first())
    }

    private fun start(cached: DetailSnapshot<T>?) {
        seriesRequest?.cancel()
        seriesCursors.clear()
        val target = state.value
        request = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            selection.load(
                fetch = { cached?.source ?: fetch(it) ?: throw NoSuchElementException() },
                show = publish@{ source, current ->
                    val work = cached?.work ?: project(source)
                    require(work.id == target.id && work.detailType == target.type)
                    store(DetailSnapshot(
                        target.id, target.type, source, work, loading = false,
                        pages = cached?.pages ?: work.detailPages(),
                    ))
                    bind(work)
                    if (!allowExtras(work)) return@publish
                    scope.launch { optional { rememberVisit(source) } }
                    if (work.isImage) related?.select(work.id)
                    val series = work.detailSeriesId
                    if (series != null && (work.isNovel || work.isImage)) {
                        requestSeries(work, series, DetailSeries(null))
                    }
                    if (work.isNovel && progress != null) launch {
                        val percent = optional { progress.invoke(work.id) }
                        currentCoroutineContext().ensureActive()
                        if (current()) store(state.value.copy(percentage = percent))
                    }
                    if (cached == null && work.isImage && sizes != null) launch sizes@{
                        val pages = optional { sizes.invoke(work.id, state.value.pages) } ?: return@sizes
                        currentCoroutineContext().ensureActive()
                        if (current()) store(state.value.copy(pages = pages))
                    }
                    extras(work, cached != null)
                },
                failed = { mutable.value = state.value.copy(loading = false, error = it) },
            )
        }
    }

    fun moreSeries() {
        val snapshot = state.value
        val work = snapshot.work ?: return
        val series = snapshot.series ?: return
        if (snapshot.loading || !work.isNovel || series.loading || !series.hasMore) return
        requestSeries(work, work.detailSeriesId ?: return, series)
    }

    private fun requestSeries(work: Work, id: Long, previous: DetailSeries) {
        val fetchPage = loadSeries ?: return
        val current = selection.currentCheck()
        var result = previous.copy(loading = true, failed = false)
        if (work.isNovel) store(state.value.copy(series = result))
        seriesRequest = scope.launch {
            // 首批分册可能全不可见。沿服务端游标有界查找当前章，不能用章节序号推算偏移。
            for (step in 0..MAX_FILTERED_PAGE_FILLS) {
                val page = optional { fetchPage(work, id, result.cursor) }
                currentCoroutineContext().ensureActive()
                if (!current()) return@launch
                if (!work.isNovel) {
                    if (page != null) store(state.value.copy(series = page))
                    return@launch
                }
                if (page == null) {
                    store(state.value.copy(series = result.copy(loading = false, failed = true)))
                    return@launch
                }
                result.cursor?.let(seriesCursors::add)
                val next = page.cursor?.takeIf { it.isNotBlank() && it !in seriesCursors }
                val books = (result.preview + page.preview).distinctBy(Work::id)
                val more = next != null && step < MAX_FILTERED_PAGE_FILLS && books.none { it.id == work.id }
                result = DetailSeries(result.watching ?: page.watching, books, next, loading = more)
                store(state.value.copy(series = result))
                if (!more) return@launch
            }
        }
    }
}

val Work.detailType: String get() = if (isImage) "illust" else kind.name.lowercase()

// 空系列对象的默认 ID 为 0，目录请求和详情入口都只接受有效 ID。
val Work.detailSeriesId: Long? get() = seriesId?.takeIf { it > 0L }
