package com.pixiv.reader.feature.reader.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.reader.state.ReaderTranslationState

@Composable
internal fun BoxScope.ReaderTranslationLayer(
    translation: ReaderTranslationState,
    themeColors: ReaderThemeColors,
    fontSize: Float,
    visible: Boolean,
    controlsVisible: Boolean,
    onMove: (Int) -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    val chromeMotion = MaterialTheme.motionScheme
    // padding 不允许负值，必须使用无过冲的 effectsSpec 并兜底非负，避免收起工具栏时弹簧过冲闪退。
    val translationBottomPadding by animateDpAsState(
        targetValue = if (controlsVisible) READER_BAR_HEIGHT + Spacing.lg else 0.dp,
        animationSpec = chromeMotion.fastEffectsSpec(),
        label = "readerTranslationPadding",
    )
    AnimatedVisibility(
        visible = translation.enabled && visible,
        enter = slideInVertically(chromeMotion.fastEffectsSpec<IntOffset>()) { it / 2 } + fadeIn(chromeMotion.fastEffectsSpec()),
        exit = slideOutVertically(chromeMotion.fastEffectsSpec<IntOffset>()) { it / 2 } + fadeOut(chromeMotion.fastEffectsSpec()),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = translationBottomPadding.coerceAtLeast(0.dp)),
    ) {
        ReaderTranslationPanel(
            state = translation,
            colors = themeColors,
            fontSize = fontSize,
            onPrevious = { onMove(-1) },
            onNext = { onMove(1) },
            onRetry = onRetry,
            onClose = onClose,
        )
    }
}
