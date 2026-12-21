package com.pixiv.reader.feature.comic.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.pixiv.api.model.ComicEpisode
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.image.ZoomableVerticalCanvas
import com.pixiv.reader.core.ui.component.input.LocalVolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.input.LocalVolumeKeyPagingEnabled
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.BackIconButton
import com.pixiv.reader.core.ui.component.layout.ExpandableBottomPanel
import com.pixiv.reader.core.ui.component.layout.ExpandablePanelTriggerButton
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.comic.R
import com.pixiv.reader.feature.comic.state.ComicPageUi
import com.pixiv.reader.feature.comic.state.ComicReaderUiState
import com.pixiv.reader.feature.comic.state.ComicReaderViewModel
import com.pixiv.reader.feature.comic.state.comicPageAtViewportCenter
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * 沉浸式竖向连续滚动（条漫）；页级失败可单页重试，末尾提供「下一话」续读入口。
 */
@Composable
fun ComicReaderRoute(
    onBack: () -> Unit,
    onOpenNext: (Long) -> Unit,
    viewModel: ComicReaderViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val hostState = rememberNotificationHostState()

    // 沉浸式：进入隐藏系统栏（边缘滑动临时呼出），离开页面时恢复
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? ComponentActivity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    UiMessageEffect(viewModel.message, hostState)

    ComicReaderContent(
        state = state,
        hostState = hostState,
        onBack = onBack,
        onRetry = viewModel::load,
        onRetryPage = viewModel::retryPage,
        onOpenNext = onOpenNext,
    )
}

@Composable
internal fun ComicReaderContent(
    state: ComicReaderUiState,
    hostState: NotificationHostState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRetryPage: (Int) -> Unit,
    onOpenNext: (Long) -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
        Box(Modifier.fillMaxSize()) {
            when (state) {
                ComicReaderUiState.Loading -> LoadingBox()
                is ComicReaderUiState.Error -> ErrorBox(
                    // 异常 message 面向用户不可读时回退通用文案（ErrorBox 内部空值兜底）
                    message = state.message,
                    onRetry = onRetry,
                )
                is ComicReaderUiState.Ready -> ComicReaderPager(
                    state = state,
                    onBack = onBack,
                    onRetryPage = onRetryPage,
                    onOpenNext = onOpenNext,
                )
            }
            NotificationHost(hostState)
        }
    }
}

@Composable
private fun ComicReaderPager(
    state: ComicReaderUiState.Ready,
    onBack: () -> Unit,
    onRetryPage: (Int) -> Unit,
    onOpenNext: (Long) -> Unit,
) {
    val episode = state.episode
    val listState = rememberLazyListState()
    val pageCount = state.pages.size
    var chromeVisible by remember(episode.id) { mutableStateOf(true) }
    var progressExpanded by remember(episode.id) { mutableStateOf(false) }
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
        val volumeKeyDispatcher = LocalVolumeKeyDispatcher.current
        val volumeKeyPaging = LocalVolumeKeyPagingEnabled.current
        DisposableEffect(volumeKeyDispatcher, volumeKeyPaging, progressExpanded, pageScrollStepPx) {
            if (volumeKeyDispatcher == null || !volumeKeyPaging || progressExpanded || pageScrollStepPx <= 0f) {
                onDispose {}
            } else {
                val unregister = volumeKeyDispatcher.register { keyCode ->
                    when (keyCode) {
                        AndroidKeyEvent.KEYCODE_VOLUME_DOWN -> {
                            scope.launch { listState.animateScrollBy(pageScrollStepPx) }
                            true
                        }
                        AndroidKeyEvent.KEYCODE_VOLUME_UP -> {
                            scope.launch { listState.animateScrollBy(-pageScrollStepPx) }
                            true
                        }
                        else -> false
                    }
                }
                onDispose { unregister() }
            }
        }
        ZoomableVerticalCanvas(
            contentKey = episode.id,
            state = listState,
            onToggleChrome = {
                chromeVisible = !chromeVisible
                if (!chromeVisible) progressExpanded = false
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            // 元数据宽高在拉取时已确定，占位即按真实比例渲染，滚动无跳动
            items(count = state.pages.size, key = { it }) { index ->
                val meta = episode.pages.orEmpty().getOrNull(index)
                ComicReaderPageItem(
                    ui = state.pages[index],
                    width = meta?.width ?: 3,
                    height = meta?.height ?: 4,
                    index = index,
                    onRetryPage = onRetryPage,
                )
            }
            item(key = "comic_reader_end") {
                ComicReaderEndSection(episode.nextEpisode, onOpenNext, footerHeight)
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
                        text = episode.workTitle.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = episode.title.orEmpty(),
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
                nextEpisode = episode.nextEpisode,
                onOpenNext = onOpenNext,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComicReaderBottomBar(
    currentPage: Int,
    pageCount: Int,
    expanded: Boolean,
    onToggleProgress: () -> Unit,
    onJump: (Int) -> Unit,
    nextEpisode: ComicEpisode?,
    onOpenNext: (Long) -> Unit,
) {
    val outline = Color.White.copy(alpha = 0.14f)
    val pageIndicator = stringResource(R.string.comic_reader_page_indicator, currentPage + 1, pageCount)
    val haptic = rememberHapticCue()
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                .navigationBarsPadding()
                .height(116.dp),
        )
        Column(
            modifier = Modifier.navigationBarsPadding().padding(horizontal = Spacing.lg).padding(bottom = Spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (pageCount > 1) {
                ExpandableBottomPanel(
                    expanded = expanded,
                    modifier = Modifier.widthIn(max = 240.dp).fillMaxWidth().padding(bottom = Spacing.smPlus),
                    anchorPivotX = 0.76f,
                ) {
                    Surface(shape = AppShapes.large, color = ImageScrim, contentColor = Color.White) {
                        Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs)) {
                            Text(pageIndicator, style = MaterialTheme.typography.labelLarge)
                            val label = stringResource(R.string.comic_reader_progress)
                            Slider(
                                value = currentPage.toFloat(),
                                onValueChange = {
                                    val target = it.roundToInt()
                                    if (target != currentPage) haptic(PixivHaptics.HapticCue.SELECT)
                                    onJump(target)
                                },
                                valueRange = 0f..(pageCount - 1).toFloat(),
                                steps = pageCount - 2,
                                enabled = expanded,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = Color.White,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                                ),
                                modifier = Modifier.semantics { contentDescription = label },
                            )
                        }
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
            ) {
                if (nextEpisode?.isReadable == true) {
                    HorizontalFloatingToolbar(
                        expanded = true,
                        modifier = Modifier.border(0.5.dp, outline, AppShapes.pill),
                        colors = FloatingToolbarDefaults.standardFloatingToolbarColors().copy(
                            toolbarContainerColor = ImageScrim,
                            toolbarContentColor = Color.White,
                        ),
                    ) {
                        IconButton(
                            onClick = {
                                haptic(PixivHaptics.HapticCue.SELECT)
                                onOpenNext(nextEpisode.id)
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.comic_reader_next))
                        }
                    }
                }
                if (pageCount > 1) {
                    ExpandablePanelTriggerButton(
                        expanded = expanded,
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onToggleProgress()
                        },
                        contentDescription = stringResource(
                            if (expanded) R.string.comic_reader_progress_collapse else R.string.comic_reader_progress_expand,
                            pageIndicator,
                        ),
                        containerColor = ImageScrim,
                        expandedContainerColor = Color(0xD92C2C32),
                        contentColor = Color.White,
                        borderColor = outline,
                        expandedBorderColor = Color.White.copy(alpha = 0.28f),
                        size = FloatingToolbarDefaults.ContainerSize,
                        shadowElevation = 0.dp,
                        collapsedContent = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.LinearScale, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Text(
                                    pageIndicator,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        },
                    )
                } else if (pageCount == 1) {
                    Text(pageIndicator, style = MaterialTheme.typography.labelLarge, color = Color.White)
                }
            }
        }
    }
}

/** 等比占位：加载中纯黑，就绪盖文件，失败给重试。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ComicReaderPageItem(
    ui: ComicPageUi,
    width: Int,
    height: Int,
    index: Int,
    onRetryPage: (Int) -> Unit,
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
        when (val page = ui) {
            is ComicPageUi.Ready -> AsyncImage(
                model = page.file,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillWidth,
            )
            is ComicPageUi.Failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.comic_reader_page_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f),
                )
                val retryInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onRetryPage(index)
                    },
                    interactionSource = retryInteraction,
                    shape = AppShapes.pill,
                    modifier = Modifier
                        .padding(top = Spacing.md)
                        .pressScale(retryInteraction),
                ) {
                    Text(stringResource(R.string.comic_reader_page_retry))
                }
            }
            ComicPageUi.Loading -> LoadingIndicator(color = Color.White.copy(alpha = 0.85f))
        }
    }
}

/** 下一话可读才给入口，否则显示「已是最新一话」。 */
@Composable
private fun ComicReaderEndSection(
    nextEpisode: ComicEpisode?,
    onOpenNext: (Long) -> Unit,
    minHeight: Dp,
) {
    val haptic = rememberHapticCue()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .navigationBarsPadding()
            .padding(top = Spacing.xl, bottom = 88.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (nextEpisode?.isReadable == true) {
            val label = stringResource(
                R.string.comic_reader_next_episode,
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
                text = stringResource(R.string.comic_reader_ended),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.6f),
            )
        }
    }
}
