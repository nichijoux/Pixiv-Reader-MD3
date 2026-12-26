package com.pixiv.reader.core.ranking.state

import com.pixiv.reader.shared.Page
import com.pixiv.reader.shared.window
import com.pixiv.reader.core.common.R as CoreR
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.RankingQuery
import com.pixiv.reader.core.common.model.RankingSession
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.ui.state.MessageViewModel
import kotlinx.coroutines.launch

/** 子类注入字段在父类构造期还不可用，首次选中后才能调用 [fetch]。 */
abstract class RankingPagedViewModel<T>(
    val modes: List<RankingModeInfo>,
    val board: RankingBoard,
    private val accepts: ((T) -> Boolean)? = null,
    private val keySelector: ((T) -> Any?)? = null,
) : MessageViewModel() {

    val session = RankingSession(
        board, modes.map { it.value },
        create = { PagedState(ranked = true, accepts = accepts, keySelector = keySelector) },
        controller = { it.controller },
        launch = { task -> viewModelScope.launch { task() } },
        first = { paged, query ->
            paged.controller.first({ fetch(query, null).window() }, { fetch(query, it).window() })
        },
    )
    val selectedDate = session.selectedDate
    val currentMode get() = session.currentMode
    fun stateFor(value: String) = session.stateFor(value)
    fun onPageSelected(value: String) = session.select(value)
    fun selectDate(date: String?) = session.selectDate(date)
    fun retry(value: String) = session.retry(value)
    fun loadMore(value: String) = session.more(value)

    protected abstract suspend fun fetch(query: RankingQuery, cursor: String?): Page<T>

    protected fun toggleFavoriteNotified(
        nowFavorite: Boolean,
        toggle: suspend (Boolean) -> Result<Unit>,
    ) {
        viewModelScope.launch {
            toggle(nowFavorite)
                .onSuccess { sendMessage(UiMessage(if (nowFavorite) CoreR.string.core_msg_bookmarked else CoreR.string.core_msg_unbookmarked)) }
                .onFailure { sendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(it.message ?: ""))) }
        }
    }
}
