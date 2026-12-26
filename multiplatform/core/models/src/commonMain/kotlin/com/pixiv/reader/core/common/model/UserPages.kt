package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.shared.Work
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 一个作者或一部作品持有自己的分页缓存。公开范围切换必须重建游标，普通分区切换保留已加载内容。 */
class UserPages<T : Any>(
    private val scope: CoroutineScope,
    val target: Long,
    private val viewer: Long,
    val work: (T) -> Work,
    private val fetch: suspend (UserListRequest, String?) -> PageBatch<T>,
    private val enrich: (suspend (List<Long>, MutableStateFlow<Map<Long, SeriesDetailInfo>>) -> Unit)? = null,
    initialFilter: FeedFilter? = FeedFilter(),
    private val filterAll: Boolean = false,
    initialPrivate: Boolean = false,
) {
    private val pages = mutableMapOf<UserList, PageController<T>>()
    private val tasks = mutableMapOf<UserList, Job>()
    private var active: UserList? = null
    private var filter = initialFilter
    private val visibility = MutableStateFlow(if (initialPrivate && target == viewer && viewer > 0) "private" else "public")
    val restrict = visibility.asStateFlow()
    private val summaries = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
    val info = summaries.asStateFlow()

    fun request(list: UserList) = UserListRequest(list, target, viewer, restrict.value == "private")

    private fun page(list: UserList) = pages.getOrPut(list) {
        PageController(keyOf = { work(it).id }, accepts = { item ->
            val row = work(item)
            val rules = filter
            when {
                row.id <= 0L || rules == null -> false
                !filterAll && list != UserList.NOVELS && list != UserList.ILLUSTRATIONS && list != UserList.MANGA -> true
                else -> rules.accepts(row.adult, row.ai, row.muted, row.creator.id, row.tags) { it }
            }
        })
    }

    fun state(list: UserList) = page(list).state

    private fun reset(list: UserList) {
        tasks.remove(list)?.cancel()
        pages[list]?.reset()
    }

    fun filter(next: FeedFilter) {
        val rules = next.withoutNovelLanguage()
        if (filter == rules) return
        filter = rules
        pages.keys.filter { filterAll || it in setOf(UserList.ILLUSTRATIONS, UserList.MANGA, UserList.NOVELS) }
            .forEach(::reset)
        active?.let(::select)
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
        if (active != list || target <= 0 || filter == null) return
        val controller = page(list)
        if (controller.state.value.busy || !more && !controller.needsInitialLoad(refresh)) return
        val request = request(list)
        tasks[list] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (more) controller.more()
            else controller.first({ fetch(request, null) }, { fetch(request, it) }, preserve = refresh && controller.state.value.hasPage, showRefreshError = true)
            ensureActive()
            if (list == UserList.NOVEL_SERIES && enrich != null) {
                val ids = controller.state.value.items.map { work(it).id }
                optional { enrich.invoke(ids, summaries) }
            }
        }
    }
}
