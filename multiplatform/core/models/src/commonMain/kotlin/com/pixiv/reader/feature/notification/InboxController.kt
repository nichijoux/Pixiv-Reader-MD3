package com.pixiv.reader.feature.notification

import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.network.model.InboxItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** 一个通知分组独占游标。回到父列表只恢复已有窗口，登出或切号后的结果不能发布。 */
class InboxController(
    private val group: Long?,
    title: String?,
    val signedIn: () -> Boolean,
    private val fetch: suspend (Long?, String?) -> PageBatch<InboxItem>,
) {
    val groupTitle = group?.let { title.orEmpty() }
    private val pages = PageController(keyOf = InboxItem::id)
    val state = pages.state

    private suspend fun page(cursor: String?): PageBatch<InboxItem> {
        check(signedIn())
        val result = fetch(group, cursor)
        check(signedIn())
        return result
    }

    fun load(scope: CoroutineScope, more: Boolean = false) {
        if (!signedIn() || state.value.busy) return
        if (!more && !pages.needsInitialLoad()) return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (more) pages.more() else pages.first({ page(null) }, ::page)
        }
    }
}
