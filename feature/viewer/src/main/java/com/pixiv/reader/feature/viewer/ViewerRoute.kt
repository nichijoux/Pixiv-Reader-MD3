package com.pixiv.reader.feature.viewer

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.LoadState
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import com.pixiv.reader.core.ui.component.image.UgoiraPlayback
import com.pixiv.reader.core.ui.component.layout.BackIconButton
import androidx.compose.foundation.layout.statusBarsPadding
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.component.detail.ReverseSearchMenuItems
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.component.image.UgoiraLoading
import com.pixiv.reader.core.ui.component.image.ZoomableImage
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.SystemBarsEffect

@Composable
fun ViewerRoute(
    onBack: () -> Unit,
    viewModel: ViewerViewModel = hiltViewModel(),
) {
    val content by viewModel.content.collectAsStateWithLifecycle()
    val display by viewModel.display.collectAsStateWithLifecycle()
    val bookmarkState by viewModel.bookmarkState.collectAsStateWithLifecycle()
    val orientation by viewModel.viewerOrientation.collectAsStateWithLifecycle()
    val volumeKeyPaging by viewModel.volumeKeyPaging.collectAsStateWithLifecycle()
    val tapPaging by viewModel.tapPaging.collectAsStateWithLifecycle()
    val gestureHintComplete by viewModel.gestureHintComplete.collectAsStateWithLifecycle()
    val haptic = rememberHapticCue()
    val bookmarkEditorOpen by viewModel.bookmarkEditor.isOpen.collectAsStateWithLifecycle()
    val editorSaving by viewModel.isEditorSaving.collectAsStateWithLifecycle()
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)
    val pages = (content as? LoadState.Content)?.data
    if (pages == null) {
        SystemBarsEffect(darkIcons = false, visible = true)
        Box(Modifier.fillMaxSize()) {
            val error = content as? LoadState.Error
            if (error == null) LoadingBox() else ErrorBox(message = error.message, onRetry = viewModel::load)
            BackIconButton(onClick = onBack, modifier = Modifier.statusBarsPadding())
        }
        return
    }

    ViewerSurface(
        contentKey = viewModel,
        pages = pages,
        start = viewModel.initialPage,
        orientation = orientation,
        display = display,
        tapPaging = tapPaging,
        volumePaging = volumeKeyPaging,
        editorOpen = bookmarkEditorOpen,
        showHints = !gestureHintComplete,
        onDismissHint = viewModel::dismissGestureHint,
        onBack = onBack,
        shown = { it.copy(bookmarked = bookmarkState.isOn) },
        onBookmark = { viewModel.toggleBookmark() },
        onEdit = { viewModel.bookmarkEditor.open() },
        onDownload = { _, index -> viewModel.download(index) },
        onExport = { _, format -> viewModel.downloadGif(format) },
        onWallpaper = viewModel::wallpaper,
        onOriginal = viewModel::originalChanged,
        onOrientation = viewModel::setViewerOrientation,
        onTapPaging = viewModel::setTapPaging,
        onVolumePaging = viewModel::setVolumeKeyPaging,
        page = { item, window, original, _ ->
            fun menu() {
                haptic(PixivHaptics.HapticCue.GESTURE_START)
                window.showMenu()
            }
            if (item.animated) {
                Box(Modifier.fillMaxSize().pointerInput(window) {
                    detectTapGestures(onTap = { window.toggleBars() }, onLongPress = { menu() })
                }) {
                    UgoiraPlayback(
                        key = viewModel,
                        modifier = Modifier.fillMaxSize(),
                        loading = { UgoiraLoading() },
                        failed = { retry -> ErrorBox(stringResource(R.string.viewer_msg_ugoira_load_failed), retry) },
                        onFailure = viewModel::animationFailed,
                        load = viewModel::animation,
                    )
                }
            } else {
                ZoomableImage(
                    model = item.image(original),
                    placeholderModel = item.info.displayUrl.takeIf { original },
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    onZoomChanged = { window.setZoomed(item.page, it) },
                    onTapAt = { offset, size -> window.tap(offset.x, size.width, tapPaging) },
                    onLongClick = ::menu,
                )
            }
        },
        strip = { item, original, _, ratio, number, record, _ ->
            ZoomableImage(
                model = item.image(original),
                placeholderModel = item.info.displayUrl.takeIf { original },
                contentDescription = null,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().aspectRatio(ratio),
                stripRatio = ratio,
                pageNumber = number,
                onSizeResolved = record,
            )
        },
        preview = { PixivImage(it.image(false), null, Modifier.fillMaxSize(), ContentScale.Crop) },
        menuExtras = { window, item ->
            ReverseSearchMenuItems(imageUrl = item.image(false) ?: item.work.cover, onDismiss = window::dismissMenu)
        },
    ) { window, hints ->
        SystemBarsEffect(darkIcons = false, visible = window.bars)
        val controls = if (window.scrubber) 152.dp else 100.dp
        val padding by animateDpAsState(
            targetValue = if (hints) controls + 168.dp else controls,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "viewerNotificationBottom",
        )
        NotificationHost(
            state = notificationHostState,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(
                start = Spacing.xl, end = Spacing.xl, bottom = padding.coerceAtLeast(0.dp),
            ),
        )
    }

    BookmarkEditSheet(
        editor = viewModel.bookmarkEditor,
        saving = editorSaving,
        onConfirm = viewModel::saveBookmarkEditor,
    )
}
