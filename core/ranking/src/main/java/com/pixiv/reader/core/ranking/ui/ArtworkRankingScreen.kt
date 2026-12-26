package com.pixiv.reader.core.ranking.ui

import com.pixiv.api.model.Illust
import com.pixiv.reader.core.ranking.state.ArtworkRankingViewModel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState

@Composable
fun ArtworkRankingScreen(
    title: String,
    emptyText: String,
    viewModel: ArtworkRankingViewModel,
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    filter: ((Illust) -> Boolean)? = null,
    listHeader: (@Composable (String?) -> Unit)? = null,
    detailPane: @Composable (Long?) -> Unit,
) {
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)
    // null = 最新榜（驱动日历入口着色与日期 chip 行）
    val currentDate by viewModel.selectedDate.collectAsStateWithLifecycle()

    RankingScaffold(
        title = title,
        onBack = onBack,
        selectedDate = currentDate,
        onSelectDate = viewModel::selectDate,
        onOpenWork = onOpenIllust,
        notifications = { NotificationHost(notificationHostState, modifier = it) },
        detailPane = detailPane,
    ) { paneEnabled, open ->
        val contentFilter = LocalContentFilter.current
        val activeFilter: ((Illust) -> Boolean)? = if (filter == null && !contentFilter.isActive) null else {
            { item -> contentFilter.accepts(item) && (filter == null || filter(item)) }
        }
        val browseItems = {
            val items = viewModel.stateFor(viewModel.currentMode).items.value
            if (activeFilter == null) items else items.filter(activeFilter)
        }
        RankingList(
            modes = viewModel.modes,
            session = viewModel.session,
            observe = { it.collectAsStateWithLifecycle().value },
            emptyText = emptyText, filteredEmptyText = emptyText,
            filter = activeFilter, filterKey = contentFilter, hasContentFilter = contentFilter.isActive,
            skeleton = { RankingIllustSkeleton(gridMinColumnWidth = RANKING_GRID_MIN_COLUMN_WIDTH) },
            gridMinColumnWidth = RANKING_GRID_MIN_COLUMN_WIDTH,
            listHeader = {
                if (listHeader != null) listHeader(currentDate) else currentDate?.let { date ->
                    RankingDateChipRow(
                        date = date,
                        onSelectDate = viewModel::selectDate,
                        onClear = { viewModel.selectDate(null) },
                    )
                }
            },
        ) { item, rank ->
            IllustCard(
                rank = rank,
                coverHeight = 220.dp,
                illust = item,
                onClick = { open(item.id) },
                browseItems = browseItems.takeUnless { paneEnabled },
                onToggleFavorite = { fav -> viewModel.toggleIllustFavorite(item.id, fav) },
                onOpenAuthor = { item.user?.id?.let(onOpenUser) },
                onTagClick = onSearchTag,
            )
        }
    }
}
