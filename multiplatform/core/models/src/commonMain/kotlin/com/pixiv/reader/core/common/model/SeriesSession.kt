package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.network.novel.ChapterDirectory
import com.pixiv.reader.core.network.novel.SeriesChapterPage
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Work
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SeriesRequestToken(val seriesId: Long, val generation: Long)

class SeriesRequestGate(initialSeriesId: Long) {
    var seriesId: Long = initialSeriesId
        private set
    private var generation = 0L

    fun currentToken() = SeriesRequestToken(seriesId, generation)

    fun switchTo(seriesId: Long) {
        this.seriesId = seriesId
        generation++
    }

    fun isCurrent(token: SeriesRequestToken): Boolean =
        token.seriesId == seriesId && token.generation == generation
}

class SeriesBatch<T>(
    val detail: Work?,
    val items: List<T>,
    val next: String?,
    val first: T? = items.firstOrNull(),
    val watched: Boolean? = detail?.bookmarked,
)

/** 目录保存未过滤的完整分册，屏幕只持有当前可见窗口。换系列时同时作废表头、首图和续页。 */
class SeriesSession<T : Any>(
    private val scope: CoroutineScope,
    initialId: Long,
    private val novel: Boolean,
    val idOf: (T) -> Long,
    private val accepts: (FeedFilter, T) -> Boolean,
    private val cover: (T) -> String?,
    private val directory: ChapterDirectory<T>? = null,
    private val bind: (Work?, SeriesRequestToken) -> Unit = { _, _ -> },
    private val fetch: suspend (Long, String?) -> SeriesBatch<T>,
) {
    val gate = SeriesRequestGate(initialId)
    private val selected = MutableStateFlow(initialId)
    val target = selected.asStateFlow()
    private val header = MutableStateFlow<Work?>(null)
    val detail = header.asStateFlow()
    private var rules: FeedFilter? = null
    private val pages = PageController<T>(keyOf = idOf, accepts = { row -> rules?.let { accepts(it, row) } == true })
    val state = pages.state
    private var task: Job? = null

    init {
        directory?.reset(initialId)
    }

    fun select(id: Long, filter: FeedFilter?) {
        val next = filter?.withoutNovelLanguage()
        if (id == gate.seriesId && rules == next) return
        task?.cancel()
        if (id != gate.seriesId) directory?.reset(id)
        gate.switchTo(id)
        selected.value = id
        rules = next
        header.value = null
        bind(null, gate.currentToken())
        pages.reset()
        if (id > 0 && next != null) reload()
    }

    fun reload() {
        val filter = rules ?: return
        val token = gate.currentToken()
        val id = token.seriesId
        if (id <= 0 || state.value.busy) return
        task = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            suspend fun page(cursor: String?): PageBatch<T> {
                val result = fetch(id, cursor)
                currentCoroutineContext().ensureActive()
                val series = result.detail
                require(series == null || series.kind == Kind.SERIES && series.id == id && series.novelSeries == novel)
                if (cursor == null && gate.isCurrent(token)) {
                    directory?.rememberFirstPage(id, SeriesChapterPage(
                        result.items, result.next, series?.pageCount ?: 0, result.watched,
                    ))
                    val thumbnail = result.first?.takeIf { accepts(filter, it) }?.let(cover)
                    header.value = series?.copy(cover = thumbnail)
                    bind(header.value, token)
                }
                return PageBatch(result.items, result.next)
            }
            pages.first({ page(null) }, { page(it) }, preserve = state.value.hasPage, showRefreshError = true)
        }
    }

    fun more() {
        if (state.value.cursor == null || state.value.busy) return
        task = scope.launch(start = CoroutineStart.UNDISPATCHED) { pages.more() }
    }
}
