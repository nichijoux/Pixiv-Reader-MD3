package com.pixiv.reader.feature.reader.ui

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.feature.reader.state.ReaderSpread
import com.pixiv.reader.feature.reader.state.indexForChar
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun PagerReaderContent(
    pagerState: PagerState,
    spreads: List<ReaderSpread>,
    pageHeight: Dp,
    contentTopInset: Dp = 0.dp,
    restoreCharOffset: Int,
    onPageChange: (index: Int, offset: Int) -> Unit,
    onPageInfo: (Int, Int) -> Unit,
    jumpToChar: Int?,
    onOpenImage: (String) -> Unit = {},
    onJumpHandled: () -> Unit = {},
    modifier: Modifier = Modifier,

) {
    val anchor = remember { ReaderAnchor(restoreCharOffset) }
    val currentOnPageChange by rememberUpdatedState(onPageChange)
    val currentOnPageInfo by rememberUpdatedState(onPageInfo)
    val currentOnJumpHandled by rememberUpdatedState(onJumpHandled)

    LaunchedEffect(spreads, jumpToChar) {
        if (spreads.isEmpty()) {
            currentOnPageInfo(0, 0)
            return@LaunchedEffect
        }
        val target = spreads.indexForChar(jumpToChar ?: anchor.offset)
        pagerState.scrollToPage(target)
        currentOnPageInfo(target, spreads.size)
        anchor.placed(jumpToChar) {
            currentOnPageChange(target, it)
            currentOnJumpHandled()
        }

        // 先定位再订阅，重排本身不把字符锚点回退到新页页首。
        var previous = target
        androidx.compose.runtime.snapshotFlow { pagerState.settledPage }.collect { index ->
            if (index != previous && index in spreads.indices) {
                previous = index
                anchor.offset = spreads[index].startChar
                currentOnPageInfo(index, spreads.size)
                currentOnPageChange(index, anchor.offset)
            }
        }
    }

    if (spreads.isEmpty()) {
        EmptyBox(stringResource(Res.string.reader_empty_content), modifier = modifier)
        return
    }

    // 吸附动画与外层点击翻页统一用 tween(220)，比默认弹簧更快到位
    val flingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        snapAnimationSpec = tween(220),
    )

    HorizontalPager(state = pagerState, flingBehavior = flingBehavior, modifier = modifier) { index ->
        val spread = spreads.getOrNull(index) ?: return@HorizontalPager
        RenderSpreadColumns(
            left = spread.left,
            right = spread.right,
            columns = spread.columns,
            containerHeight = pageHeight,
            contentTopInset = contentTopInset,
            onOpenImage = onOpenImage,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
