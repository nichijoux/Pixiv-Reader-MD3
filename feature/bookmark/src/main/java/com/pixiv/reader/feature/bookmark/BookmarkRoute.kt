package com.pixiv.reader.feature.bookmark

import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.shared.novelCard
import com.pixiv.reader.core.ui.component.grid.fallbackCoverHeight
import com.pixiv.reader.core.ui.component.card.IllustCard
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget

@Composable
fun BookmarkRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    detailPane: @Composable (WorkDetailTarget) -> Unit,
    // 小说分区标签搜小说类型；空则复用 [onSearchTag]
    onNovelSearchTag: ((String) -> Unit)? = null,
    viewModel: BookmarkViewModel = hiltViewModel(),
) {
    val host = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, host)
    val filter = LocalContentFilter.current
    BookmarkScreen(
        viewModel.collection, viewModel.scope, viewModel.batch, onBack,
        onOpen = { if (it.work.isNovel) onOpenNovel(it.work.id) else onOpenIllust(it.work.id) },
        loadTags = viewModel::tagsFor, removed = viewModel::removed, failed = viewModel::failed,
        report = viewModel::report, detailPane = { target, _, _ -> detailPane(target) },
        notifications = { NotificationHost(host, modifier = it) },
        visible = if (filter.isActive) ({ filter.acceptsWork(it.work.adult, it.work.ai) }) else null,
        queueImages = viewModel::download,
    ) { row, items, modifier, checked, toggle, open, favorite ->
        val work = row.work
        val author = { if (work.creator.id > 0) onOpenUser(work.creator.id) }
        val image = row.image
        if (image != null) {
            IllustCard(
                image, open, modifier.fillMaxWidth(), fallbackCoverHeight(image.id),
                onOpenAuthor = author, browseItems = { items.mapNotNull(UserEntry::image) },
                onToggleFavorite = favorite, selectionMode = toggle != null,
                selected = checked, onToggleSelect = toggle,
            )
        } else {
            NovelCard(
                work.novelCard(), open, author, favorite, onNovelSearchTag ?: onSearchTag, onOpenSeries,
                modifier = modifier, selectionMode = toggle != null, selected = checked, onToggleSelect = toggle,
            )
        }
    }
}
