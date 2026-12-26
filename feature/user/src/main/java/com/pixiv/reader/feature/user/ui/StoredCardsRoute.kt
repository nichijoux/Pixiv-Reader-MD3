package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.ui.component.card.UserEntryCard
import com.pixiv.reader.core.ui.component.list.FeedPage
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.shared.Kind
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
import com.pixiv.reader.feature.user.state.StoredCardsViewModel

@Composable
fun StoredCardsRoute(
    later: Boolean,
    onBack: () -> Unit,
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
        onBack = onBack,
        detail = detailPane,
        pages = pages,
        preview = ::WorkDetailTarget,
        filter = LocalContentFilter.current,
        feed = { _, page ->
            val rows by page.collectAsStateWithLifecycle()
            FeedPage(PagedUiState(rows, false, false, false, null), {}, {})
        },
    ) { entry, rows, modifier, open ->
        val item = remember(entry, unknown, untitled) {
            val work = entry.work
            when {
                work.kind == Kind.USER && work.creator.name.isEmpty() ->
                    UserEntry(work.copy(creator = work.creator.copy(name = unknown)), null)
                work.isNovel && work.title.isEmpty() -> UserEntry(work.copy(title = untitled), null, null)
                else -> entry
            }
        }
        UserEntryCard(
            item, rows, pages, { open(item.work) }, modifier, tag = if (item.work.isNovel) ({}) else null,
            series = { if (!later) pages.openSeries(it) },
            unknown = { viewModel.bookmarkFromUnknown(item.work) },
        )
    }
}
