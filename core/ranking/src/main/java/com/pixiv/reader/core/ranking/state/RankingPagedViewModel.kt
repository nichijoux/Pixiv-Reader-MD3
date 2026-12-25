package com.pixiv.reader.core.ranking.state

import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.RankingQuery
import com.pixiv.reader.core.common.model.validRankingDate
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.ui.state.MessageViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 子类注入字段在父类构造期还不可用，首次选中后才能调用 [loadInitialFor]。 */
abstract class RankingPagedViewModel<T>(
    val modes: List<RankingModeInfo>,
    val board: RankingBoard,
    private val accepts: ((T) -> Boolean)? = null,
    private val keySelector: ((T) -> Any?)? = null,
) : MessageViewModel() {

    private val pages = mutableMapOf<RankingQuery, PagedState<T>>()
    private val queued = mutableSetOf<RankingQuery>()

    /** yyyy-MM-dd；null = 最新榜 */
    private val _selectedDate = MutableStateFlow<String?>(null)
    val selectedDate: StateFlow<String?> = _selectedDate.asStateFlow()

    var currentMode: String = modes.firstOrNull()?.value.orEmpty()
        private set

    private fun supports(value: String) = value in board.modes && modes.any { it.value == value }

    /** 同 mode 同日期必须返回同一实例，否则 UI 每帧新建 PagedState 会反复重载。 */
    fun stateFor(value: String): PagedState<T> =
        pages.getOrPut(board.request(value, _selectedDate.value)) {
            PagedState(ranked = true, accepts = accepts, keySelector = keySelector)
        }

    /** 仅首次进入才加载，数据已驻留则不重复请求。 */
    fun onPageSelected(value: String) {
        if (!supports(value)) return
        currentMode = value
        loadInitial(value)
    }

    /**
     * 只更新状态、不清理缓存：UI 监听 [selectedDate] 重建列表后经 [onPageSelected] 触发重载。
     */
    fun selectDate(date: String?) {
        if (_selectedDate.value == date || !validRankingDate(date)) return
        _selectedDate.value = date
    }

    /** 始终重拉该段当前日期的第一页。 */
    fun retry(value: String) = loadInitial(value, force = true)

    fun loadMore(value: String) {
        if (!supports(value)) return
        val paged = stateFor(value)
        viewModelScope.launch { paged.loadMore() }
    }

    private fun loadInitial(value: String, force: Boolean = false) {
        if (!supports(value)) return
        val query = board.request(value, _selectedDate.value)
        val paged = stateFor(value)
        if (!paged.needsInitialLoad(force) || !queued.add(query)) return
        viewModelScope.launch {
            try {
                loadInitialFor(paged, query)
            } finally {
                queued.remove(query)
            }
        }
    }

    protected abstract suspend fun loadInitialFor(paged: PagedState<T>, query: RankingQuery)

    protected fun toggleFavoriteNotified(
        nowFavorite: Boolean,
        bookmarkedRes: Int,
        unbookmarkedRes: Int,
        actionFailedRes: Int,
        toggle: suspend (Boolean) -> Result<Unit>,
    ) {
        viewModelScope.launch {
            toggle(nowFavorite)
                .onSuccess { sendMessage(UiMessage(if (nowFavorite) bookmarkedRes else unbookmarkedRes)) }
                .onFailure { sendMessage(UiMessage(actionFailedRes, listOf(it.message ?: ""))) }
        }
    }
}
