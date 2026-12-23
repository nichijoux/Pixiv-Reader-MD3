package com.pixiv.reader.feature.reader.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.feature.reader.state.ReaderPrefsState
import com.pixiv.reader.feature.reader.state.indexForChar
import com.pixiv.reader.feature.reader.state.rememberReaderTextStyle
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.launch

/** 一次阅读会话内，边缘点击、快捷键和音量键始终操作当前纸面。 */
class ReaderPaperState {
    var pageInfo by mutableStateOf(0 to 0)
        private set
    var scrollStep = 1
        internal set
    private var chapter: ChapterLayout? = null
    private var previous: (() -> Unit)? = null
    private var next: (() -> Unit)? = null

    fun previousPage() { previous?.invoke() }
    fun nextPage() { next?.invoke() }

    internal fun bind(chapter: ChapterLayout?) {
        this.chapter = chapter
        previous = null
        next = null
        pageInfo = 0 to 0
    }

    internal fun bindTurns(previous: () -> Unit, next: () -> Unit) {
        this.previous = previous
        this.next = next
    }

    internal fun reportPage(index: Int, count: Int) {
        // 首屏窗口覆盖的范围有限，不能当成整章报告进度。
        if (chapter?.complete == true) pageInfo = index to count
    }

    fun seekTarget(fraction: Float, textLength: Int): Int {
        val spreads = chapter?.takeIf { it.complete }?.spreads
        if (spreads.isNullOrEmpty()) return (textLength * fraction).toInt().coerceIn(0, textLength)
        return spreads[(fraction * spreads.size).toInt().coerceIn(spreads.indices)].startChar
    }
}

/** 纸面覆盖系统栏，只有文字排版需要避让。所有加载状态沿用读者选择的纸张配色。 */
@Composable
fun ReaderDocument(
    state: LoadState<NovelDocument?>,
    themeColors: ReaderThemeColors,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (NovelDocument) -> Unit,
) {
    Box(Modifier.fillMaxSize().then(modifier)) {
        Crossfade(
            targetState = state,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "readerLoadState",
        ) { current ->
            when (current) {
                LoadState.Loading -> ReaderScopedTheme(themeColors) { LoadingBox() }
                is LoadState.Error -> ReaderScopedTheme(themeColors) { ErrorBox(current.message, onRetry) }
                is LoadState.Content -> {
                    val document = current.data
                    if (document == null) {
                        ReaderScopedTheme(themeColors) { EmptyBox(stringResource(Res.string.reader_empty_content)) }
                    } else {
                        content(document)
                    }
                }
            }
        }
    }
}

@Composable
fun ReaderChapterPaper(
    state: ReaderPaperState,
    document: NovelDocument,
    layout: ReaderLayout,
    prefs: ReaderPrefsState,
    themeColors: ReaderThemeColors,
    fontFamily: FontFamily,
    restoreOffset: Int,
    jumpToChar: Int?,
    onJumpHandled: () -> Unit,
    onPosition: (offset: Int, atEnd: Boolean, scrolling: Boolean) -> Unit,
    onOpenImage: (String) -> Unit,
    barsVisible: Boolean,
    onCloseBars: () -> Unit,
    onToggleBars: () -> Unit,
    onPrevChapterRequest: () -> Unit,
    onNextChapterRequest: () -> Unit,
    onFailure: (Exception) -> Unit,
    modifier: Modifier = Modifier,
    fixedWidth: Boolean = false,
) {
    // 单双页共用组合位置。系统栏覆盖纸面，正文排版单独扣除安全区。
    AdaptiveContentBox(maxWidth = layout.maxPaperWidth) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val width = LocalDensity.current.readerTextWidth(constraints.maxWidth, layout.columns)
            val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val height = (maxHeight - PAGE_V_PADDING * 2 - top - bottom - READER_STATUS_BAR_HEIGHT)
                .coerceAtLeast(1.dp)
            val style = rememberReaderTextStyle(
                prefs.fontSize, prefs.lineHeight, fontFamily, prefs.fontWeight,
                prefs.paragraphIndent, prefs.letterSpacing,
            )
            val scrolling = prefs.pageMode == ReaderPageMode.SCROLL
            val chapter = rememberChapterLayout(
                document, restoreOffset, style, prefs.paragraphSpacing, width, height, layout.columns,
                scrolling, fixedWidth = fixedWidth, onFailure = onFailure,
            )
            if (chapter == null) {
                ReaderScopedTheme(themeColors) { LoadingBox() }
                return@BoxWithConstraints
            }
            DisposableEffect(state, chapter, prefs.pageMode) {
                state.bind(chapter)
                onDispose { state.bind(null) }
            }
            val pending = jumpToChar.takeIf { chapter.complete }
            CompositionLocalProvider(LocalContentColor provides themeColors.text) {
                if (scrolling) {
                    val viewport = constraints
                    SideEffect {
                        state.scrollStep = (maxOf(1, viewport.maxHeight / 38) *
                            maxOf(1, viewport.maxWidth / 20)).coerceAtLeast(32)
                    }
                    ScrollReaderContent(
                        items = chapter.items,
                        complete = chapter.complete,
                        viewportHeight = viewport.maxHeight,
                        restoreCharOffset = restoreOffset,
                        jumpToChar = pending,
                        onPosition = onPosition,
                        onPageInfo = state::reportPage,
                        onOpenImage = onOpenImage,
                        onJumpHandled = onJumpHandled,
                        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                            .padding(bottom = READER_STATUS_BAR_HEIGHT),
                    )
                } else {
                    val spreads = chapter.spreads
                    val changed: (Int, Int) -> Unit = { index, offset ->
                        onPosition(offset, chapter.complete && index == spreads.lastIndex, false)
                    }
                    val previous: () -> Unit = { if (chapter.complete) onPrevChapterRequest() }
                    val next: () -> Unit = { if (chapter.complete) onNextChapterRequest() }
                    if (prefs.pageMode == ReaderPageMode.SIMULATION) {
                        SimulationPageContent(
                            spreads = spreads,
                            columns = layout.columns,
                            pageHeight = height,
                            contentTopInset = top,
                            backgroundColor = themeColors.background,
                            restoreCharOffset = restoreOffset,
                            jumpToChar = pending,
                            onPageChange = changed,
                            onPageInfo = state::reportPage,
                            onOpenImage = onOpenImage,
                            barsVisible = barsVisible,
                            onCloseBars = onCloseBars,
                            onToggleBars = onToggleBars,
                            onPrevChapterRequest = previous,
                            onNextChapterRequest = next,
                            onJumpHandled = onJumpHandled,
                            onBindTurnActions = state::bindTurns,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        val pager = rememberPagerState(initialPage = spreads.indexForChar(restoreOffset)) { spreads.size }
                        val scope = rememberCoroutineScope()
                        fun turn(direction: Int, atBoundary: () -> Unit) {
                            val target = pager.currentPage + direction
                            if (target in spreads.indices) {
                                scope.launch { pager.animateScrollToPage(target, animationSpec = tween(220)) }
                            } else if (spreads.isNotEmpty()) {
                                atBoundary()
                            }
                        }
                        SideEffect { state.bindTurns({ turn(-1, previous) }, { turn(1, next) }) }
                        PagerReaderContent(
                            pagerState = pager,
                            spreads = spreads,
                            pageHeight = height,
                            contentTopInset = top,
                            restoreCharOffset = restoreOffset,
                            jumpToChar = pending,
                            onPageChange = changed,
                            onPageInfo = state::reportPage,
                            onOpenImage = onOpenImage,
                            onJumpHandled = onJumpHandled,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}
