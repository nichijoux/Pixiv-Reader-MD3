package com.pixiv.reader.feature.viewer

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.SwipeDown
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewStream
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.GestureHintCard
import com.pixiv.reader.core.ui.component.feedback.GestureHintItem
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

enum class ViewerGestureHintKind(
    val icon: ImageVector,
    val textRes: UiStringId,
) {
    ZOOM_AND_QUICK_MENU(Icons.Filled.TouchApp, Res.string.viewer_hint_zoom_menu),
    SEAMLESS_CANVAS(Icons.Filled.ViewStream, Res.string.viewer_hint_seamless),
    UGOIRA_EXPORT(Icons.Filled.Gif, Res.string.viewer_hint_ugoira),
    MULTIPAGE_SCRUBBER(Icons.Filled.LinearScale, Res.string.viewer_hint_multipage),
    PAGING_OPTIONS(Icons.Filled.Tune, Res.string.viewer_hint_paging_options),
    PULL_DISMISS(Icons.Filled.SwipeDown, Res.string.viewer_hint_pull_dismiss),
}

fun buildViewerGestureHints(
    isGif: Boolean,
    pageCount: Int,
    orientation: ViewerOrientation,
): List<ViewerGestureHintKind> = when {
    isGif -> listOf(
        ViewerGestureHintKind.UGOIRA_EXPORT,
        ViewerGestureHintKind.PULL_DISMISS,
    )
    orientation == ViewerOrientation.SEAMLESS && pageCount > 1 -> listOf(
        ViewerGestureHintKind.SEAMLESS_CANVAS,
        ViewerGestureHintKind.MULTIPAGE_SCRUBBER,
        ViewerGestureHintKind.PAGING_OPTIONS,
    )
    orientation == ViewerOrientation.SEAMLESS -> listOf(
        ViewerGestureHintKind.SEAMLESS_CANVAS,
        ViewerGestureHintKind.PULL_DISMISS,
    )
    pageCount > 1 -> listOf(
        ViewerGestureHintKind.ZOOM_AND_QUICK_MENU,
        ViewerGestureHintKind.MULTIPAGE_SCRUBBER,
        ViewerGestureHintKind.PAGING_OPTIONS,
    )
    else -> listOf(
        ViewerGestureHintKind.ZOOM_AND_QUICK_MENU,
        ViewerGestureHintKind.PULL_DISMISS,
    )
}

@Composable
fun BoxScope.ViewerGestureHints(
    visible: Boolean,
    isGif: Boolean,
    pageCount: Int,
    orientation: ViewerOrientation,
    scrubberExpanded: Boolean,
    onDismiss: () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val controlsPadding = if (scrubberExpanded) 152.dp else 100.dp
    val hintBottomPadding by animateDpAsState(
        targetValue = controlsPadding,
        animationSpec = motion.fastEffectsSpec(),
        label = "viewerHintBottom",
    )
    val gestureHints = remember(isGif, pageCount, orientation) {
        buildViewerGestureHints(isGif = isGif, pageCount = pageCount, orientation = orientation)
    }.map { kind ->
        GestureHintItem(icon = kind.icon, text = stringResource(kind.textRes))
    }
    GestureHintCard(
        visible = visible,
        title = stringResource(Res.string.viewer_hint_title),
        items = gestureHints,
        onDismiss = onDismiss,
        containerColor = Color(0xE618181E),
        contentColor = Color.White,
        secondaryContentColor = Color.White.copy(alpha = 0.84f),
        accentColor = MaterialTheme.colorScheme.primaryContainer,
        borderColor = Color.White.copy(alpha = 0.16f),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = hintBottomPadding.coerceAtLeast(0.dp)),
    )
}
