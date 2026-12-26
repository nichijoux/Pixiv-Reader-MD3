package com.pixiv.reader.core.detail.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.PixivConstants
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.detail.state.WorkDetailViewModel
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.component.detail.DetailControls
import com.pixiv.reader.core.ui.component.detail.DetailWithComments
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import com.pixiv.reader.core.ui.component.detail.rememberDetailSeed
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.PanePlaceholder

@Composable
fun WorkDetailViewModel<*>.controls(): DetailControls {
    val bookmark by bookmarkState.collectAsStateWithLifecycle()
    val follow by authorFollowState.collectAsStateWithLifecycle()
    val watch by watchlistState.collectAsStateWithLifecycle()
    val privacy by bookmarkEditor.committedRestrict.collectAsStateWithLifecycle()
    return DetailControls(
        bookmark.isOn, bookmark.inFlight, bookmark.isOn && privacy == PixivConstants.RESTRICT_PRIVATE,
        follow.isOn, follow.inFlight, watch, ::toggleBookmark, bookmarkEditor::open,
        ::toggleFollowAuthor, ::toggleWatchlist,
    )
}

@Composable
fun WorkDetailViewModel<*>.detailMessages(): NotificationHostState {
    val state = rememberNotificationHostState()
    UiMessageEffect(message, state)
    val saving by isEditorSaving.collectAsStateWithLifecycle()
    BookmarkEditSheet(editor = bookmarkEditor, saving = saving, onConfirm = ::saveBookmarkEditor)
    return state
}

@Composable
fun WorkDetailViewModel<*>.errorText(error: Exception?): String? {
    val message = error?.let(::failure) ?: return null
    return stringResource(message.res, *message.args.toTypedArray())
}

/** 退场保留最后目标。右栏内继续看相关作品时，仅在最初目标消费左栏种子。 */
@Composable
fun <T : Any> WorkDetailPane(
    selectedId: Long?,
    placeholder: String,
    viewModel: WorkDetailViewModel<T>,
    coverKey: (Long) -> String,
    openComments: (Long) -> Unit,
    comments: @Composable (() -> Unit) -> Unit,
    content: @Composable (DetailSnapshot<T>, HeroSeed?, (Long) -> Unit, () -> Unit) -> Unit,
) {
    var last by remember { mutableStateOf(selectedId) }
    if (selectedId != null) last = selectedId
    val initial = last
    if (initial == null) {
        PanePlaceholder(text = placeholder)
        return
    }
    var active by remember(initial) { mutableLongStateOf(initial) }
    val seed = rememberDetailSeed(coverKey(initial))
    LaunchedEffect(active, viewModel) { viewModel.switchTo(active) }
    val snapshot by viewModel.uiState.collectAsStateWithLifecycle()
    val messages = viewModel.detailMessages()
    Box(Modifier.fillMaxSize()) {
        key(active) {
            val target = active
            val matched = snapshot.takeIf { it.id == target } ?: DetailSnapshot(target, snapshot.type)
            DetailWithComments(coverKey(target), { openComments(target) }, comments) { show ->
                content(matched, seed.takeIf { target == initial }, { active = it }, show)
            }
        }
        NotificationHost(messages, Modifier.align(Alignment.BottomCenter), contentModifier = Modifier.navigationBarsPadding())
    }
}
