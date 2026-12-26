package com.pixiv.reader.core.ui.component.feedback

import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.ui.UiStringId

/** 删除和撤销都跟随宿主会话，事务未提交或没有匹配行时不显示可撤销通知。 */
class LibraryEdits(
    val launch: (suspend () -> Unit) -> Unit,
    private val notify: suspend (UiStringId, List<Any>, () -> Unit) -> Unit,
) {
    fun remove(
        message: UiStringId,
        arguments: (Int) -> List<Any> = { emptyList() },
        take: suspend () -> LocalResult?,
    ) = launch {
        val removed = take() ?: return@launch
        if (removed.count > 0) notify(message, arguments(removed.count)) { launch(removed.undo) }
    }
}
