package com.pixiv.reader.feature.user.state

import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.common.model.StoredCategory
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.LibraryEdits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import com.pixiv.reader.shared.resources.*

/** 历史类型筛选（作品 / 小说 / 用户；作品段涵盖插画/漫画/动图）。 */
enum class HistoryFilter(val targetType: String, val labelRes: UiStringId) {
    ILLUST(StoredCategory.ILLUST.type, Res.string.user_label_works),
    NOVEL(StoredCategory.NOVEL.type, Res.string.user_label_novels),
    USER(StoredCategory.USER.type, Res.string.history_filter_user);

    fun empty(later: Boolean) = when (this) {
        ILLUST -> if (later) Res.string.read_later_empty_illust_title else Res.string.history_empty_illust
        NOVEL -> if (later) Res.string.read_later_empty_novel_title else Res.string.history_empty_novel
        USER -> Res.string.history_empty_user
    }
}

class StoredItems<T>(
    scope: CoroutineScope,
    val later: Boolean,
    private val actions: LocalActions,
    private val edits: LibraryEdits,
    val work: (T) -> Work,
    observe: (String) -> Flow<List<T>>,
    private val take: suspend (String) -> LocalResult?,
) {
    val tabs = HistoryFilter.entries.filterNot { later && it == HistoryFilter.USER }
    private val items = TypedItems(scope, observe)
    fun page(tab: HistoryFilter) = items.forType(tab.targetType)

    fun clear(tab: HistoryFilter) {
        val label = if (later) Res.string.read_later_cleared_count else Res.string.history_cleared_count
        edits.remove(label, { listOf(it) }) {
            actions.clearStored(tab.targetType, later) { take(tab.targetType) }
        }
    }
}
