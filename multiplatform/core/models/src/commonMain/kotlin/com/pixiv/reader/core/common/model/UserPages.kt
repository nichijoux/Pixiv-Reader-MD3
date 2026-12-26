package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.WorkEntry
import com.pixiv.reader.shared.allows
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 一个作者或一部作品持有自己的分页缓存。公开范围切换必须重建游标，普通分区切换保留已加载内容。 */
class UserPages<T : WorkEntry>(
    private val scope: CoroutineScope,
    val target: Long,
    private val viewer: Long,
    private val fetch: suspend (UserListRequest, String?) -> PageBatch<T>,
    private val enrich: (suspend (List<Long>, MutableStateFlow<Map<Long, SeriesDetailInfo>>) -> Unit)? = null,
    initialFilter: FeedFilter? = FeedFilter(),
    private val filterAll: Boolean = false,
    initialPrivate: Boolean = false,
    private val current: () -> Boolean = { true },
) {
    private val pages = mutableMapOf<UserList, PageController<T>>()
    private val tasks = mutableMapOf<UserList, Job>()
    private var active: UserList? = null
    private val rules = MutableStateFlow(initialFilter?.withoutNovelLanguage())
    val filters = rules.asStateFlow()
    private val visibility = MutableStateFlow(if (initialPrivate && target == viewer && viewer > 0) "private" else "public")
    val restrict = visibility.asStateFlow()
    private val summaries = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
    val info = summaries.asStateFlow()
    val isCurrent get() = scope.isActive && current()

    fun request(list: UserList) = UserListRequest(list, target, viewer, restrict.value == "private")

    // 画师作品网格在展示时筛选，切换过滤偏好仍能还原已加载的作品和游标。
    private fun filtersWindow(list: UserList) = list.feed != Feed.USER_WORKS && (filterAll || list == UserList.NOVELS)

    private fun page(list: UserList) = pages.getOrPut(list) {
        PageController(keyOf = { it.work.id }, accepts = { item ->
            val row = item.work
            val filter = rules.value
            when {
                row.id <= 0L || filter == null -> false
                list.feed == Feed.USER_WORKS -> row.isImage && row.creator.id == target
                !filtersWindow(list) -> true
                else -> filter.accepts(row.adult, row.ai, row.muted, row.creator.id, row.tags) { it }
            }
        })
    }

    fun state(list: UserList) = page(list).state

    fun loadedWorks(): List<T> {
        val list = active?.takeIf { it.feed == Feed.USER_WORKS && isCurrent } ?: return emptyList()
        val filter = rules.value ?: return emptyList()
        return pages[list]?.items?.value.orEmpty().filter { filter.allows(it.work) }
    }

    fun cancel() {
        for ((list, task) in tasks) {
            task.cancel()
            val page = pages[list] ?: continue
            // 旧首屏可能仍在退出，返回时应能立即重试。已加载的页保留原游标。
            if (!page.state.value.hasPage && page.state.value.busy) page.reset()
        }
        tasks.clear()
    }

    private fun reset(list: UserList) {
        tasks.remove(list)?.cancel()
        pages[list]?.reset()
    }

    fun filter(next: FeedFilter) {
        val filter = next.withoutNovelLanguage()
        if (rules.value == filter) return
        val pending = rules.value == null
        rules.value = filter
        pages.keys.filter(::filtersWindow).forEach(::reset)
        active?.takeIf { pending || filtersWindow(it) }?.let(::select)
    }

    fun restrict(list: UserList, value: String) {
        if (!request(list).canSelectVisibility || value == restrict.value || value !in setOf("private", "public")) return
        visibility.value = value
        pages.keys.filter { request(it).canSelectVisibility }.forEach(::reset)
        select(list)
    }

    fun select(list: UserList) {
        active = list
        load(list, false)
    }

    fun retry(list: UserList) = load(list, false, refresh = true)
    fun more(list: UserList) = load(list, true)

    private fun load(list: UserList, more: Boolean, refresh: Boolean = false) {
        if (active != list || target <= 0 || rules.value == null || !isCurrent) return
        val controller = page(list)
        if (controller.state.value.busy || !more && !controller.needsInitialLoad(refresh)) return
        val request = request(list)
        suspend fun read(cursor: String?): PageBatch<T> {
            val result = fetch(request, cursor)
            if (!isCurrent) throw CancellationException("账号会话已切换")
            return result
        }
        tasks[list] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (more) controller.more()
            else controller.first({ read(null) }, ::read, preserve = refresh && controller.state.value.hasPage, showRefreshError = true)
            ensureActive()
            if (list == UserList.NOVEL_SERIES && enrich != null) {
                val ids = controller.state.value.items.map { it.work.id }
                optional { enrich.invoke(ids, summaries) }
            }
        }
    }
}
