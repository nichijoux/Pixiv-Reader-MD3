package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.ui.component.layout.BackIconButton
import com.pixiv.reader.core.ui.component.layout.LocalDetailPaneColor
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing

@Composable
fun NovelBannerLayout(
    height: Dp,
    coverModifier: Modifier = Modifier,
    cover: @Composable () -> Unit,
) {
    Box(modifier = Modifier.fillMaxWidth().height(height).then(coverModifier)) {
        cover()
        // 顶部 scrim：悬浮白色返回按钮无圆底，需渐变保证浅色封面上可见
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(NOVEL_BANNER_SCRIM_HEIGHT)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.30f),
                            1f to Color.Transparent,
                        ),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(NOVEL_BANNER_GRADIENT_HEIGHT)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            1f to LocalDetailPaneColor.current.takeOrElse { MaterialTheme.colorScheme.surface },
                        ),
                    ),
                ),
        )
    }
}

@Composable
internal fun FloatingBackButton(onBack: () -> Unit, modifier: Modifier = Modifier) {
    BackIconButton(
        onClick = onBack,
        modifier = modifier
            .statusBarsPadding()
            .padding(Spacing.xs)
            .size(Sizes.s40),
        tint = Color.White,
    )
}

/** 正文限宽居中（banner 仍全宽沉浸）。 */
@Composable
internal fun NovelCenteredBox(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = MAX_CONTENT_WIDTH_DP.dp),
        ) {
            content()
        }
    }
}
