package com.pixiv.reader.feature.bookmark

import com.pixiv.reader.core.ui.component.card.UserEntryCard
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.Destination
import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget

@Composable
fun BookmarkRoute(
    onBack: () -> Unit,
    pages: PageActions,
    detailPane: @Composable (WorkDetailTarget) -> Unit,
    viewModel: BookmarkViewModel = hiltViewModel(),
) {
    val host = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, host)
    val filter = LocalContentFilter.current
    BookmarkScreen(
        viewModel.collection, viewModel.scope, viewModel.batch, onBack,
        onOpen = { pages.navigate(Destination.Detail(it.work)) },
        loadTags = viewModel::tagsFor, removed = viewModel::removed, failed = viewModel::failed,
        report = viewModel::report, detailPane = { target, _, _ -> detailPane(target) },
        notifications = { NotificationHost(host, modifier = it) },
        visible = if (filter.isActive) ({ filter.acceptsWork(it.work.adult, it.work.ai) }) else null,
        queueImages = viewModel::download,
    ) { row, items, modifier, checked, toggle, open, favorite ->
        UserEntryCard(row, items, pages, open, modifier, checked, toggle, favorite)
    }
}
