package com.pixiv.reader.feature.reader.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.GestureHintCard
import com.pixiv.reader.core.ui.component.feedback.GestureHintItem
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.reader.R
import com.pixiv.reader.feature.reader.state.ReaderPrefsState

internal enum class ReaderGestureHintKind(
    val icon: ImageVector,
    @param:StringRes val textRes: UiStringId,
) {
    CENTER_TOOLBAR(Icons.Filled.TouchApp, R.string.reader_hint_center_toolbar),
    PINCH_FONT_SIZE(Icons.Filled.FormatSize, R.string.reader_hint_pinch_font),
    LEFT_EDGE_BRIGHTNESS(Icons.Filled.Brightness6, R.string.reader_hint_left_brightness),
    VOLUME_KEY_PAGING(Icons.AutoMirrored.Filled.VolumeUp, R.string.reader_hint_volume_paging),
}

internal fun buildReaderGestureHints(
    pageMode: ReaderPageMode,
    volumeKeyPaging: Boolean,
): List<ReaderGestureHintKind> = when (pageMode) {
    ReaderPageMode.SCROLL -> listOf(
        ReaderGestureHintKind.CENTER_TOOLBAR,
        ReaderGestureHintKind.PINCH_FONT_SIZE,
    )
    ReaderPageMode.PAGINATE,
    ReaderPageMode.SIMULATION,
    -> buildList {
        add(ReaderGestureHintKind.CENTER_TOOLBAR)
        add(ReaderGestureHintKind.PINCH_FONT_SIZE)
        add(
            if (volumeKeyPaging) {
                ReaderGestureHintKind.VOLUME_KEY_PAGING
            } else {
                ReaderGestureHintKind.LEFT_EDGE_BRIGHTNESS
            },
        )
    }
}

@Composable
internal fun BoxScope.ReaderGestureHints(
    visible: Boolean,
    prefs: ReaderPrefsState,
    themeColors: ReaderThemeColors,
    onDismiss: () -> Unit,
) {
    val gestureHints = remember(prefs.pageMode, prefs.volumeKeyPaging) {
        buildReaderGestureHints(prefs.pageMode, prefs.volumeKeyPaging)
    }.map { kind ->
        GestureHintItem(icon = kind.icon, text = stringResource(kind.textRes))
    }
    GestureHintCard(
        visible = visible,
        title = stringResource(R.string.reader_hint_title),
        items = gestureHints,
        onDismiss = onDismiss,
        containerColor = themeColors.topBar,
        contentColor = themeColors.text,
        secondaryContentColor = themeColors.secondary,
        accentColor = themeColors.text,
        borderColor = themeColors.divider,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = Spacing.xl),
    )
}
