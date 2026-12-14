package com.pixiv.reader.feature.reader.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.ui.graphics.vector.ImageVector
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.feature.reader.R

internal enum class ReaderGestureHintKind(
    val icon: ImageVector,
    @param:StringRes val textRes: Int,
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
