package com.pixiv.reader.feature.comic.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.mapContent
import com.pixiv.reader.core.common.model.ComicFront
import com.pixiv.reader.core.network.model.promotion
import com.pixiv.reader.core.network.model.tile
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.comic.state.ComicHomeViewModel
import com.pixiv.reader.feature.comic.state.ComicRankingPage

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ComicHomeRoute(
    onBack: () -> Unit,
    onOpenWork: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    viewModel: ComicHomeViewModel = hiltViewModel(),
) {
    val top by viewModel.top.collectAsStateWithLifecycle()
    val topRefreshing by viewModel.topRefreshing.collectAsStateWithLifecycle()
    val ranking by viewModel.ranking.collectAsStateWithLifecycle()
    val rankingRefreshing by viewModel.rankingRefreshing.collectAsStateWithLifecycle()
    val notificationHost = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHost)

    ComicHomeLayout(
        onBack, onOpenWork, onOpenSearch,
        top = top.mapContent { data ->
            ComicFront(data.banners.map { it.promotion() }, data.recentWorks.map { it.tile() })
        },
        topRefreshing = topRefreshing,
        ranking = ComicRankingPage(ranking.labels, ranking.selectedMode, ranking.selectedLabel,
            ranking.loadState.mapContent { works -> works.map { it.tile() } }),
        rankingRefreshing = rankingRefreshing,
        loadTop = viewModel::loadTop,
        refreshRanking = viewModel::refreshRanking,
        selectRankingMode = viewModel::selectRankingMode,
        selectLabel = viewModel::selectLabel,
        retry = viewModel::retry,
        snackbarHost = { NotificationHost(notificationHost, modifier = Modifier.navigationBarsPadding()) },
    )
}
