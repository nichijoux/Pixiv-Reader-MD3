package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.data.authorInfo
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.user.state.BlockedViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BlockedRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit = {},
    onOpenIllust: (Long) -> Unit = {},
    onOpenNovel: (Long) -> Unit = {},
    viewModel: BlockedViewModel = hiltViewModel(),
) {
    val mutedUsers by viewModel.mutedUsers.collectAsStateWithLifecycle()
    val mutedTags by viewModel.mutedTags.collectAsStateWithLifecycle()
    val localTags by viewModel.localTags.collectAsStateWithLifecycle()
    val localBlockedWorks by viewModel.localBlockedWorks.collectAsStateWithLifecycle()
    val localBlockedUsers by viewModel.localBlockedUsers.collectAsStateWithLifecycle()
    val filterSpamComments by viewModel.filterSpamComments.collectAsStateWithLifecycle()
    val commentFilterRules by viewModel.commentFilterRules.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val serverError by viewModel.serverError.collectAsStateWithLifecycle()
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)
    BlockedLayout(
        mutedUsers = mutedUsers.map { it.user?.authorInfo() },
        mutedTags = mutedTags.map { it.translated_name ?: it.tag_name.orEmpty() },
        localTags = localTags, localBlockedWorks = localBlockedWorks, localBlockedUsers = localBlockedUsers,
        filterSpamComments = filterSpamComments, commentFilterRules = commentFilterRules,
        isLoading = isLoading, serverError = serverError != null,
        onBack = onBack, onOpenUser = onOpenUser, onOpenIllust = onOpenIllust, onOpenNovel = onOpenNovel,
        onRemoveTag = viewModel::removeLocalTag,
        onRemoveWork = viewModel::removeLocalBlockedWork,
        onRemoveUser = viewModel::removeLocalBlockedUser,
        onSetSpamFilter = viewModel::setFilterSpamComments,
        onRemoveRule = viewModel::removeCommentFilterRule,
        onRetry = viewModel::load,
        onClearTags = viewModel::clearLocalTags,
        onAddTag = viewModel::addLocalTag,
        onAddRule = viewModel::addCommentFilterRule,
        snackbarHost = { NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding()) },
    )
}
