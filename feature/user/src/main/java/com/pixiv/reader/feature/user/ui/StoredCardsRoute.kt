package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.ui.component.card.userCards
import com.pixiv.reader.core.ui.component.list.FeedPage
import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.shared.PageActions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.HistoryFilter
import com.pixiv.reader.feature.user.state.StoredCardsViewModel
import com.pixiv.reader.feature.user.state.inPaneOrder

@Composable
fun StoredCardsRoute(
    later: Boolean,
    pages: PageActions,
    detailPane: @Composable (WorkDetailTarget) -> Unit,
    viewModel: StoredCardsViewModel = hiltViewModel(),
) {
    val items = if (later) viewModel.later else viewModel.history
    val detail = rememberWorkDetailState(later)
    val notifications = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notifications)

    val untitled = stringResource(R.string.untitled)
    val unknown = stringResource(R.string.unknown_user)
    StoredWorkLayout(
        items = items,
        pane = detail,
        selectedId = WorkDetailTarget::id,
        detail = detailPane,
        cards = userCards(pages, unknown, untitled),
        bookmarkUnknown = viewModel::bookmarkFromUnknown,
        bookTag = {}, bookSeries = { if (!later) pages.openSeries(it) },
        filter = LocalFeedFilter.current.content,
        feed = { tab, page, dual ->
            val rows by page.collectAsStateWithLifecycle()
            val displayed = if (dual && !later && tab != HistoryFilter.USER) {
                // 集合相等忽略顺序，只有增删作品或重新进入时才重取数据库顺序。
                val ids = remember(rows) { rows.mapTo(linkedSetOf()) { it.work.id } }
                val order = remember(page, ids) { ids }
                remember(rows, order) { if (order === ids) rows else rows.inPaneOrder(order) }
            } else rows
            FeedPage(PagedUiState(displayed, false, false, false, null), {}, {})
        },
    )
}
