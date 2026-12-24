package com.pixiv.reader.feature.comic.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.model.ComicChapter
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.image.ZoomableVerticalCanvas
import com.pixiv.reader.core.ui.component.input.LocalVolumeKeyPagingEnabled
import com.pixiv.reader.core.ui.component.input.VolumeKeyPaging
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.BackIconButton
import com.pixiv.reader.core.ui.component.layout.ImageActionBar
import com.pixiv.reader.core.ui.component.layout.ImagePageSlider
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.component.layout.computeDetailActionBarBottomPadding
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.comic.state.comicPageAtViewportCenter
import com.pixiv.reader.shared.design.BackHandler
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.launch

@Composable
fun <T> ComicReaderLayout(
    state: LoadState<T>,
    onRetry: () -> Unit,
    notifications: @Composable () -> Unit = {},
    content: @Composable (T) -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
        Box(Modifier.fillMaxSize()) {
            when (state) {
                LoadState.Loading -> LoadingBox()
                is LoadState.Error -> ErrorBox(message = state.message, onRetry = onRetry)
                is LoadState.Content -> content(state.data)
            }
            notifications()
        }
    }
}

@Composable
fun ComicReaderPager(
    episodeId: Long,
    workTitle: String,
    title: String,
    nextEpisode: ComicChapter?,
    pageCount: Int,
    onBack: () -> Unit,
    onOpenNext: (Long) -> Unit,
    pageContent: @Composable (Int) -> Unit,
) {
    val listState = rememberLazyListState()
    var chromeVisible by remember(episodeId) { mutableStateOf(true) }
    var progressExpanded by remember(episodeId) { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
    BackHandler(enabled = progressExpanded) { progressExpanded = false }
    val currentPage by remember(pageCount) {
        derivedStateOf {
            comicPageAtViewportCenter(listState.layoutInfo, listState.firstVisibleItemIndex, pageCount)
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || event.key != Key.Escape) {
                    return@onPreviewKeyEvent false
                }
                when {
                    progressExpanded -> progressExpanded = false
                    chromeVisible -> chromeVisible = false
                    else -> onBack()
                }
                true
            }
            .focusRequester(focusRequester)
            .focusable(),
    ) {
        val footerHeight = maxHeight / 2
        val scope = rememberCoroutineScope()
        val pageScrollStepPx = with(LocalDensity.current) { (maxHeight * 0.85f).toPx() }
        VolumeKeyPaging(
            enabled = LocalVolumeKeyPagingEnabled.current && !progressExpanded && pageScrollStepPx > 0f,
        ) { forward ->
            scope.launch { listState.animateScrollBy(if (forward) pageScrollStepPx else -pageScrollStepPx) }
        }
        ZoomableVerticalCanvas(
            contentKey = episodeId,
            state = listState,
            onToggleChrome = {
                chromeVisible = !chromeVisible
                if (!chromeVisible) progressExpanded = false
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            // 元数据宽高在拉取时已确定，占位即按真实比例渲染，滚动无跳动
            items(count = pageCount, key = { it }) { index -> pageContent(index) }
            item(key = "comic_reader_end") {
                ComicReaderEndSection(nextEpisode, onOpenNext, footerHeight)
            }
        }

        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(
            visible = chromeVisible,
            enter = slideInVertically(motion.fastEffectsSpec<IntOffset>()) { -it } + fadeIn(motion.fastEffectsSpec()),
            exit = slideOutVertically(motion.fastEffectsSpec<IntOffset>()) { -it } + fadeOut(motion.fastEffectsSpec()),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ImageScrim)
                    .statusBarsPadding()
                    .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackIconButton(onClick = onBack, tint = Color.White)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = workTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = slideInVertically(motion.fastEffectsSpec<IntOffset>()) { it } + fadeIn(motion.fastEffectsSpec()),
            exit = slideOutVertically(motion.fastEffectsSpec<IntOffset>()) { it } + fadeOut(motion.fastEffectsSpec()),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ComicReaderBottomBar(
                currentPage = currentPage,
                pageCount = pageCount,
                expanded = progressExpanded,
                onToggleProgress = { progressExpanded = !progressExpanded },
                onJump = { page ->
                    val layout = listState.layoutInfo
                    val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
                    listState.requestScrollToItem(page, -center)
                },
                nextEpisode = nextEpisode,
                onOpenNext = onOpenNext,
            )
        }
    }
}

@Composable
private fun ComicReaderBottomBar(
    currentPage: Int,
    pageCount: Int,
    expanded: Boolean,
    onToggleProgress: () -> Unit,
    onJump: (Int) -> Unit,
    nextEpisode: ComicChapter?,
    onOpenNext: (Long) -> Unit,
) {
    val pageIndicator = stringResource(Res.string.comic_reader_page_indicator, currentPage + 1, pageCount)
    val haptic = rememberHapticCue()
    val buttons: (@Composable () -> Unit)? = if (nextEpisode?.isReadable == true || pageCount == 1) {
        {
            if (nextEpisode?.isReadable == true) {
                IconButton(
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onOpenNext(nextEpisode.id)
                    },
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(Res.string.comic_reader_next))
                }
            }
            if (pageCount == 1) {
                Text(pageIndicator, style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
        }
    } else null
    ImageActionBar(
        pageIndicator = pageIndicator,
        showProgress = pageCount > 1,
        expanded = expanded,
        progressDescription = stringResource(
            if (expanded) Res.string.comic_reader_progress_collapse else Res.string.comic_reader_progress_expand,
            pageIndicator,
        ),
        onToggleProgress = onToggleProgress,
        actions = buttons,
    ) {
        ImagePageSlider(
            currentPage, pageCount, pageIndicator, stringResource(Res.string.comic_reader_progress), expanded, onJump,
        )
    }
}

/** 等比占位：加载中纯黑，就绪盖文件，失败给重试。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ComicReaderPage(
    page: LoadState<T>,
    width: Int,
    height: Int,
    onRetry: () -> Unit,
    image: @Composable (T) -> Unit,
) {
    val ratio = if (width > 0 && height > 0) width.toFloat() / height else 3f / 4f
    val haptic = rememberHapticCue()
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        when (page) {
            is LoadState.Content -> image(page.data)
            is LoadState.Error -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(Res.string.comic_reader_page_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f),
                )
                val retryInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onRetry()
                    },
                    interactionSource = retryInteraction,
                    shape = AppShapes.pill,
                    modifier = Modifier
                        .padding(top = Spacing.md)
                        .pressScale(retryInteraction),
                ) {
                    Text(stringResource(Res.string.comic_reader_page_retry))
                }
            }
            LoadState.Loading -> LoadingIndicator(color = Color.White.copy(alpha = 0.85f))
        }
    }
}

/** 下一话可读才给入口，否则显示「已是最新一话」。 */
@Composable
private fun ComicReaderEndSection(
    nextEpisode: ComicChapter?,
    onOpenNext: (Long) -> Unit,
    minHeight: Dp,
) {
    val haptic = rememberHapticCue()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .navigationBarsPadding()
            .padding(top = Spacing.xl, bottom = computeDetailActionBarBottomPadding(LocalBottomNavBarStyle.current) + Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (nextEpisode?.isReadable == true) {
            val label = stringResource(
                Res.string.comic_reader_next_episode,
                nextEpisode.numberingTitle.orEmpty(),
            )
            val nextInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onOpenNext(nextEpisode.id)
                },
                interactionSource = nextInteraction,
                shape = AppShapes.pill,
                modifier = Modifier.pressScale(nextInteraction),
            ) { Text(label) }
        } else {
            Text(
                text = stringResource(Res.string.comic_reader_ended),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.6f),
            )
        }
    }
}
