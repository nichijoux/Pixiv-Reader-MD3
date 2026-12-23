package com.pixiv.reader.feature.comic.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.network.model.tile
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.comic.state.ComicSearchViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComicSearchRoute(
    onBack: () -> Unit,
    onOpenWork: (Long) -> Unit,
    viewModel: ComicSearchViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val items by viewModel.resultsPaged.items.collectAsStateWithLifecycle()
    val isLoading by viewModel.resultsPaged.isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.resultsPaged.isLoadingMore.collectAsStateWithLifecycle()
    val hasMore by viewModel.resultsPaged.hasMore.collectAsStateWithLifecycle()
    val error by viewModel.resultsPaged.error.collectAsStateWithLifecycle()
    val notificationHost = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHost)

    ComicSearchLayout(
        onBack, onOpenWork, query, items.map { it.tile() }, isLoading, isLoadingMore, hasMore, error,
        search = viewModel::search,
        retry = viewModel::retry,
        loadMore = viewModel::loadMore,
        snackbarHost = { NotificationHost(notificationHost, modifier = Modifier.navigationBarsPadding()) },
    )
}
