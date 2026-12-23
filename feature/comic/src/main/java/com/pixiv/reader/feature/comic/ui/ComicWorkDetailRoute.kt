package com.pixiv.reader.feature.comic.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.common.mapContent
import com.pixiv.reader.core.network.model.chapterEntry
import com.pixiv.reader.core.network.model.details
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.comic.state.ComicChaptersPage
import com.pixiv.reader.feature.comic.state.ComicWorkDetailViewModel

/** 免费章节点进阅读器，付费章节只提示锁定（服务端 sales_type 决定）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComicWorkDetailRoute(
    onBack: () -> Unit,
    onOpenReader: (Long) -> Unit,
    viewModel: ComicWorkDetailViewModel = hiltViewModel(),
) {
    val work by viewModel.work.collectAsStateWithLifecycle()
    val episodes by viewModel.episodes.collectAsStateWithLifecycle()
    val notificationHost = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHost)

    ComicWorkLayout(
        onBack = onBack, onOpenReader = onOpenReader,
        work = work.mapContent { it.details() },
        episodes = ComicChaptersPage(episodes.ascending, episodes.loadState.mapContent { entries ->
            entries.map { it.chapterEntry() }
        }),
        retry = viewModel::retry, toggleOrder = viewModel::toggleOrder,
        formatLikes = { formatCount(it.toLong()) },
        parseColor = { Color(AndroidColor.parseColor(it)) },
        onLocked = { notificationHost.show(it, type = NotificationType.Info) },
        snackbarHost = { NotificationHost(notificationHost, modifier = Modifier.navigationBarsPadding()) },
    )
}
