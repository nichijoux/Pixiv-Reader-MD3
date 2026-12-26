package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.config.NovelLanguageFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 缓存以服务端查询为键。语言只影响展示，切换语言不重置名次、游标或日期。 */
class RankingSession<T, P>(
    val board: RankingBoard,
    private val modes: List<String>,
    private val create: (RankingQuery) -> P,
    private val controller: (P) -> PageController<T>,
    private val launch: (suspend () -> Unit) -> Job,
    private val first: suspend (P, RankingQuery) -> Unit,
    initial: RankingQuery = board.request(modes.firstOrNull().orEmpty()),
) {
    private val pages = mutableMapOf<RankingQuery, P>()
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

    fun stateFor(value: String): P {
        val key = query(value)
        return pages.getOrPut(key) { create(key) }
    }

    fun pageFor(mode: String) = controller(stateFor(mode))

    fun select(mode: String) {
        if (!supports(mode)) return
        currentMode = mode
        load(mode)
    }

    fun retry(mode: String) = load(mode, force = true)

    private fun load(mode: String, force: Boolean = false) {
        if (!supports(mode)) return
        val key = query(mode)
        val page = stateFor(mode)
        if (!controller(page).needsInitialLoad(force) || !queued.add(key)) return
        // 在调度前冻结日期和目标页，后续切换不能改变排队请求的归属。
        launch {
            try {
                first(page, key)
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
        pages.values.forEach { controller(it).invalidate() }
        pages.clear()
    }
}
