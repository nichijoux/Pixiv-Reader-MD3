package com.pixiv.reader.core.common.model

import com.pixiv.reader.shared.Page
import com.pixiv.reader.shared.window
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 缓存以服务端查询为键，展示筛选不重置名次、游标或日期。 */
class RankingSession<T>(
    val board: RankingBoard,
    private val modes: List<String>,
    private val launch: (suspend () -> Unit) -> Job,
    private val fetch: suspend (RankingQuery, String?) -> Page<T>,
    private val keyOf: ((T) -> Any?)? = null,
    private val accepts: ((T) -> Boolean)? = null,
    private val preserve: Boolean = false,
    initial: RankingQuery = board.request(modes.firstOrNull().orEmpty()),
) {
    private val pages = mutableMapOf<RankingQuery, PageController<T>>()
    private val queued = mutableSetOf<RankingQuery>()
    private val date = MutableStateFlow(initial.date)
    private val language = MutableStateFlow(NovelLanguageFilter.ALL)
    private var overridden = false
    val selectedDate = date.asStateFlow()
    val languageFilter = language.asStateFlow()
    var currentMode = initial.mode
        private set

    fun selectDate(value: String?) {
        if (validRankingDate(value) && (value == null || board != RankingBoard.USERS)) date.value = value
    }

    fun defaultLanguage(value: NovelLanguageFilter) {
        if (!overridden) language.value = value
    }

    fun selectLanguage(value: NovelLanguageFilter) {
        overridden = true
        language.value = value
    }

    fun query(value: String) = board.request(value, date.value)

    private fun supports(value: String) = value in board.modes && value in modes

    private fun page(key: RankingQuery) = pages.getOrPut(key) {
        PageController(ranked = true, accepts = accepts, keyOf = keyOf)
    }

    fun pageFor(mode: String) = page(query(mode))

    // 桌面查看器可能在榜单离开组合后才取横滑范围，保留最后展示的规则，不复制分页数据。
    var browseFilter: ((T) -> Boolean)? = null

    fun loaded(key: RankingQuery = query(currentMode)): List<T> {
        val items = pages[key]?.items?.value.orEmpty()
        return browseFilter?.let { items.filter(it) } ?: items
    }

    fun select(mode: String) {
        if (!supports(mode)) return
        currentMode = mode
        load(mode)
    }

    fun retry(mode: String) = load(mode, force = true)

    private fun load(mode: String, force: Boolean = false) {
        if (!supports(mode)) return
        val key = query(mode)
        val page = page(key)
        if (!page.needsInitialLoad(force) || !queued.add(key)) return
        // 在调度前冻结日期和目标页，后续切换不能改变排队请求的归属。
        launch {
            try {
                page.first(
                    { fetch(key, null).window() }, { fetch(key, it).window() },
                    preserve = preserve, showRefreshError = preserve,
                )
            } finally {
                queued.remove(key)
            }
        }
    }

    fun more(mode: String) {
        if (!supports(mode)) return
        val page = pageFor(mode)
        launch { page.more() }
    }

    fun invalidate() {
        browseFilter = null
        pages.values.forEach { it.invalidate() }
        pages.clear()
    }
}
