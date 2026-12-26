package com.pixiv.reader.feature.discover.ui

import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ranking.ui.RankingPage
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.discover.state.ArtworkRankingViewModel
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.resources.Res
import com.pixiv.reader.shared.resources.manga_ranking_preview_placeholder
import com.pixiv.reader.shared.design.localizedString
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.ui.component.detail.defaultIllustDetailStrings
import com.pixiv.reader.feature.discover.R

@Composable
fun ArtworkRankingRoute(
    board: RankingBoard,
    pages: PageActions,
    onBack: () -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
) {
    val viewModel = hiltViewModel<ArtworkRankingViewModel, ArtworkRankingViewModel.Factory>(
        creationCallback = { it.create(board) },
    )
    val host = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, host)
    val date by viewModel.selectedDate.collectAsStateWithLifecycle()
    val filter = LocalContentFilter.current
    val regular = board == RankingBoard.ILLUST || board == RankingBoard.MANGA
    RankingPage(
        viewModel.session, rememberWorkDetailState(false, date), onBack,
        work = UserEntry::work, preview = { WorkDetailTarget(it.id, WorkPaneKind.ILLUST) }, onOpen = { pages.openIllust(it.id) },
        observe = { it.collectAsStateWithLifecycle().value }, filterKey = filter,
        contentFilter = if (filter.isActive) ({ filter.acceptsWork(it.work.adult, it.work.ai) }) else null,
        notifications = { NotificationHost(host, modifier = it) },
        detail = { target ->
            val strings = defaultIllustDetailStrings()
            IllustDetailWithCommentsPane(
                selectedId = target.id,
                placeholder = if (regular) localizedString(Res.string.manga_ranking_preview_placeholder)
                    else stringResource(R.string.ranking_preview_placeholder),
                onOpenUser = pages::openUser, onOpenViewer = onOpenViewer, onSearchTag = pages::searchIllustTag,
                strings = if (regular) strings else strings.copy(expand = stringResource(R.string.ranking_detail_expand)),
            )
        },
    ) { entry, rank, open, browse ->
        val item = requireNotNull(entry.image)
        IllustCard(
            item, open, coverHeight = 220.dp, rank = rank,
            browseItems = browse?.let { rows -> { rows().mapNotNull(UserEntry::image) } },
            onToggleFavorite = { viewModel.toggleIllustFavorite(item.id, it) },
            onOpenAuthor = { item.user?.id?.let(pages::openUser) }, onTagClick = pages::searchIllustTag,
        )
    }
}
