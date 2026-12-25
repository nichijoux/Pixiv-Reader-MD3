package com.pixiv.reader.feature.comic.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.comic.state.ComicHomeViewModel
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ComicHomeRoute(
    onBack: () -> Unit,
    onOpenWork: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    viewModel: ComicHomeViewModel = hiltViewModel(),
) {
    val home = viewModel.home
    val top by home.top.result.collectAsStateWithLifecycle()
    val topRefreshing by home.top.refreshing.collectAsStateWithLifecycle()
    val ranking by home.ranking.collectAsStateWithLifecycle()
    val rankingRefreshing by home.rankingRefreshing.collectAsStateWithLifecycle()
    val notificationHost = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHost)

    ComicHomeLayout(
        onBack, onOpenWork, onOpenSearch,
        top = top, topRefreshing = topRefreshing,
        ranking = ranking, rankingRefreshing = rankingRefreshing,
        loadTop = home::loadTop, refreshRanking = home::refreshRanking,
        selectRankingMode = home::selectRankingMode, selectLabel = home::selectLabel,
        retry = home::retry,
        snackbarHost = { NotificationHost(notificationHost, modifier = Modifier.navigationBarsPadding()) },
    )
}
