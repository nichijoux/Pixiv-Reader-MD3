package com.pixiv.reader.feature.reader.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.feature.reader.R
import com.pixiv.reader.feature.reader.state.ReaderPage
import com.pixiv.reader.feature.reader.state.ReaderSpread
import com.pixiv.reader.feature.reader.state.ReaderTapZone
import com.pixiv.reader.feature.reader.state.readerTapZone
import com.pixiv.reader.feature.reader.state.spreadIndexForChar
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 回弹/翻过动画基准时长（ms，按剩余行程比例缩短）。 */
private const val SETTLE_BASE_MS = 300

/** 回弹/翻过动画最短时长（ms）。 */
private const val SETTLE_MIN_MS = 120

private val flingSpeed = 1200.dp

/** 折痕阴影长度（单页宽比例）。 */
private const val FOLD_SHADOW_FRACTION = 0.35f

private enum class Phase { IDLE, DRAGGING, SETTLING }

/**
 * 正在翻转的纸张：任意时刻至多一个，正反面绑定同一方向与同一实时折痕，拖动全程不改 currentIndex。
 * touch 为拖动点 A（书脊坐标，已 clamp），press 为按下手指数点：A 从角点出发按相对位移驱动，
 * 按下时零折叠。
 */
private data class TurnState(
    val direction: TurnDirection,
    val topCorner: Boolean,
    val touch: Offset,
    val press: Offset,
    val chapterBoundary: Boolean = false,
)

/**
 * 仿真翻页：物理纸张双面翻转 + 动态折痕 + 半平面裁剪。跨页 N = 左页 P(2N-1) | 右页 P(2N)，
 * 相邻两页是同一张纸的正反面；折痕 = 拖动点 A 与角点 B 的垂直平分线，正反面共享同一张纸，
 * 经 reflect(折痕)∘reflect(书脊) 复合变换映射，全翻时退化为恒等、背面恰好平铺到目标页槽。
 * 单页回看从屏幕左缘掀起，背面直接反射当前页。
 */
@Composable
fun SimulationPageContent(
    spreads: List<ReaderSpread>,
    columns: Int,
    pageHeight: Dp,
    contentTopInset: Dp = 0.dp,
    backgroundColor: Color,
    restoreCharOffset: Int,
    jumpToChar: Int?,
    onPageChange: (Int, Boolean) -> Unit,
    onPageInfo: (Int, Int) -> Unit,
    onOpenImage: (String) -> Unit = {},
    barsVisible: Boolean = false,
    onCloseBars: () -> Unit = {},
    onToggleBars: () -> Unit = {},
    onPrevChapterRequest: () -> Unit = {},
    onNextChapterRequest: () -> Unit = {},
    onJumpHandled: () -> Unit = {},
    onBindTurnActions: ((prev: () -> Unit, next: () -> Unit) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var restored by remember { mutableStateOf(false) }
    val currentIndex = remember { mutableIntStateOf(0) }
    var anchorChar by remember { mutableIntStateOf(restoreCharOffset) }
    // pointerInput 内部读取最新列表、工具栏可见性与回调，防止目录异步加载或重排后捕获陈旧闭包。
    val currentSpreads by rememberUpdatedState(spreads)
    val currentBarsVisible by rememberUpdatedState(barsVisible)
    val currentOnCloseBars by rememberUpdatedState(onCloseBars)
    val currentOnToggleBars by rememberUpdatedState(onToggleBars)
    val currentOnPrevChapter by rememberUpdatedState(onPrevChapterRequest)
    val currentOnNextChapter by rememberUpdatedState(onNextChapterRequest)
    val currentOnPageChange by rememberUpdatedState(onPageChange)
    val currentOnPageInfo by rememberUpdatedState(onPageInfo)
    val currentOnJumpHandled by rememberUpdatedState(onJumpHandled)
    var phase by remember { mutableStateOf(Phase.IDLE) }
    var turn by remember { mutableStateOf<TurnState?>(null) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var positioned by remember(spreads, columns) { mutableStateOf(false) }

    fun cancelTurn() {
        settleJob?.cancel()
        settleJob = null
        turn = null
        phase = Phase.IDLE
    }

    LaunchedEffect(spreads, columns, jumpToChar) {
        if (positioned && jumpToChar == null) return@LaunchedEffect
        cancelTurn()
        if (spreads.isEmpty()) return@LaunchedEffect
        positioned = true
        val anchor = jumpToChar ?: if (restored) anchorChar else restoreCharOffset
        val index = spreads.spreadIndexForChar(anchor)
        currentIndex.intValue = index
        anchorChar = anchor
        restored = true
        currentOnPageInfo(index, spreads.size)
        currentOnPageChange(index, jumpToChar != null)
        if (jumpToChar != null) currentOnJumpHandled()
    }

    if (spreads.isEmpty()) {
        EmptyBox(stringResource(R.string.reader_empty_content), modifier = modifier)
        return
    }

    fun canTurnForward(): Boolean =
        currentSpreads.isNotEmpty() && currentIndex.intValue < currentSpreads.size - 1

    fun canTurnBackward(): Boolean =
        currentSpreads.isNotEmpty() && currentIndex.intValue > 0

    /** 书页几何快照（页宽 = 双页半屏 / 单页整屏，页高 = 排版页高）。 */
    fun geomFor(w: Float, h: Float): BookGeometry = BookGeometry(if (columns >= 2) w / 2f else w, h)
    fun currentGeom() = geomFor(viewport.width.toFloat(), viewport.height.toFloat())

    fun turnCornerFor(t: TurnState, geom: BookGeometry): Offset =
        if (columns <= 1 && t.direction == TurnDirection.BACKWARD) {
            Offset(0f, if (t.topCorner) 0f else geom.pageHeight)
        } else {
            turnCorner(geom, t.direction, t.topCorner)
        }


    suspend fun settleTurn(complete: Boolean) {
        val t = turn ?: return
        val geom = currentGeom()
        val corner = turnCornerFor(t, geom)
        // 单页回看时折痕只走拖动点的一半，需移动到 2W 才能完全露出上一页。
        val target = when {
            !complete -> corner
            columns <= 1 && t.direction == TurnDirection.BACKWARD ->
                Offset(2f * geom.pageWidth, corner.y)
            else -> Offset(-corner.x, corner.y)
        }
        val from = t.touch
        val full = 2f * geom.pageWidth
        // 时长按剩余行程比例收缩（从角点起手的整程用基准时长）
        val remain = (target - from).getDistance()
        val duration = (SETTLE_BASE_MS * (remain / full.coerceAtLeast(1f)))
            .toInt().coerceIn(SETTLE_MIN_MS, SETTLE_BASE_MS)
        val anim = Animatable(0f)
        anim.animateTo(1f, tween(duration, easing = EaseOutCubic)) {
            // 跳转等外部操作已复位（phase 离开 SETTLING）则放弃本次收尾
            if (phase == Phase.SETTLING) {
                turn = t.copy(
                    touch = Offset(
                        from.x + (target.x - from.x) * anim.value,
                        from.y + (target.y - from.y) * anim.value,
                    ),
                )
            }
        }
        if (phase != Phase.SETTLING) return
        if (complete && currentSpreads.isNotEmpty()) {
            val delta = if (t.direction == TurnDirection.FORWARD) 1 else -1
            val index = (currentIndex.intValue + delta).coerceIn(0, currentSpreads.lastIndex)
            currentIndex.intValue = index
            anchorChar = currentSpreads[index].startChar
            currentOnPageInfo(index, currentSpreads.size)
            currentOnPageChange(index, true)
        }
        turn = null
        phase = Phase.IDLE
    }

    /** 点击翻页（九宫格左右区）：从静止位起手直接播完整翻过动画。 */
    fun startTapTurn(direction: TurnDirection, tapPoint: Offset, w: Float, h: Float) {
        if (currentSpreads.isEmpty()) return
        val geom = geomFor(w, h)
        val topCorner = tapPoint.y < h / 2f
        val t = TurnState(direction, topCorner, touch = Offset.Zero, press = Offset.Zero)
        // A = B 起手：首帧无折叠（静态），动画随拖动点远离角点连续展开
        turn = t.copy(touch = turnCornerFor(t, geom))
        phase = Phase.SETTLING
        settleJob = scope.launch { settleTurn(complete = true) }
    }

    fun handleSideTap(direction: TurnDirection, offset: Offset, w: Float, h: Float) {
        if (currentBarsVisible) {
            currentOnCloseBars()
        } else if (phase == Phase.IDLE) {
            val canTurn = if (direction == TurnDirection.FORWARD) canTurnForward() else canTurnBackward()
            if (canTurn) startTapTurn(direction, offset, w, h)
            else if (direction == TurnDirection.FORWARD) currentOnNextChapter()
            else currentOnPrevChapter()
        }
    }

    androidx.compose.runtime.SideEffect {
        onBindTurnActions?.invoke(
            {
                if (viewport.width > 0 && viewport.height > 0) {
                    handleSideTap(TurnDirection.BACKWARD, Offset(0f, viewport.height * 0.5f), viewport.width.toFloat(), viewport.height.toFloat())
                }
            },
            {
                if (viewport.width > 0 && viewport.height > 0) {
                    handleSideTap(TurnDirection.FORWARD, Offset(viewport.width.toFloat(), viewport.height * 0.5f), viewport.width.toFloat(), viewport.height.toFloat())
                }
            },
        )
    }

    fun finishDrag(complete: Boolean) {
        if (phase != Phase.DRAGGING) return
        val t = turn ?: return
        if (t.chapterBoundary) {
            turn = null
            phase = Phase.IDLE
            if (complete) {
                if (t.direction == TurnDirection.FORWARD) currentOnNextChapter()
                else currentOnPrevChapter()
            }
        } else {
            phase = Phase.SETTLING
            settleJob = scope.launch { settleTurn(complete) }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .onSizeChanged {
                cancelTurn()
                viewport = it
            }
            .pointerInput(columns) {
                detectTapGestures(onTap = { offset ->
                    if (currentSpreads.isEmpty()) return@detectTapGestures
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    // 井字九宫格（与翻页模式共用 readerTapZone 判定）：中间格切换工具栏；
                    // 左右半区翻页（工具栏显示时仅关闭，防误翻）
                    when (readerTapZone(offset.x, offset.y, w, h)) {
                        ReaderTapZone.CENTER -> currentOnToggleBars()
                        ReaderTapZone.LEFT -> handleSideTap(TurnDirection.BACKWARD, offset, w, h)
                        ReaderTapZone.RIGHT -> handleSideTap(TurnDirection.FORWARD, offset, w, h)
                    }
                })
            }
            .pointerInput(columns, spreads, viewport, jumpToChar) {
                val tracker = VelocityTracker()
                val threshold = flingSpeed.toPx()
                detectDragGestures(
                    orientationLock = Orientation.Horizontal,
                    shouldAwaitTouchSlop = { true },
                    onDragStart = { down, slop, _ ->
                        if (phase != Phase.IDLE || currentSpreads.isEmpty()) return@detectDragGestures
                        if (currentBarsVisible) {
                            currentOnCloseBars()
                            return@detectDragGestures
                        }
                        val forward = slop.position.x < down.position.x
                        val direction = if (forward) TurnDirection.FORWARD else TurnDirection.BACKWARD
                        val geom = geomFor(size.width.toFloat(), size.height.toFloat())
                        val t = TurnState(
                            direction = direction,
                            topCorner = down.position.y < geom.pageHeight / 2f,
                            touch = Offset.Zero,
                            press = down.position,
                            chapterBoundary = if (forward) !canTurnForward() else !canTurnBackward(),
                        )
                        tracker.resetTracking()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        turn = t.copy(touch = turnCornerFor(t, geom))
                        phase = Phase.DRAGGING
                    },
                    onDrag = { change, _ ->
                        if (phase != Phase.DRAGGING) return@detectDragGestures
                        val t = turn ?: return@detectDragGestures
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (t.chapterBoundary) return@detectDragGestures
                        val geom = geomFor(size.width.toFloat(), size.height.toFloat())
                        val corner = turnCornerFor(t, geom)
                        val delta = change.position - t.press
                        val inward = if (t.direction == TurnDirection.FORWARD) -delta.x else delta.x
                        val touch = if (inward <= 0f) corner else {
                            val dy = delta.y.coerceIn(-inward, inward)
                            clampDragPoint(geom, corner, corner + Offset(delta.x, dy))
                        }
                        turn = t.copy(touch = touch)
                    },
                    onDragEnd = { up ->
                        val t = turn ?: return@detectDragGestures
                        tracker.addPosition(up.uptimeMillis, up.position)
                        finishDrag(
                            shouldCompleteTurn(
                                t.direction, up.position.x - t.press.x, size.width.toFloat(),
                                tracker.calculateVelocity().x, threshold,
                            ),
                        )
                    },
                    onDragCancel = { finishDrag(false) },
                )
            },
    ) {
        val pageW = constraints.maxWidth.toFloat()

        val density = LocalDensity.current
        val bookW = if (columns >= 2) pageW / 2f else pageW
        val spineScreenX = if (columns >= 2) bookW else 0f
        val slotWidthDp = with(density) { bookW.toDp() }
        val i = currentIndex.intValue
        val turnV = turn?.takeUnless { it.chapterBoundary }
        val forward = turnV?.direction != TurnDirection.BACKWARD

        // 静态层保留未翻动的一侧，并在被掀起的纸下铺好目标页。
        val staticPair: Pair<ReaderPage?, ReaderPage?> = when {
            turnV == null -> {
                val s = spreads.getOrNull(i)
                s?.left to (if (columns >= 2) s?.right else null)
            }
            forward -> when {
                columns >= 2 -> {
                    val s = spreads.getOrNull(i)
                    val n = spreads.getOrNull(i + 1)
                    s?.left to n?.right
                }
                else -> spreads.getOrNull(i + 1)?.left to null
            }
            else -> when {
                columns >= 2 -> {
                    val p = spreads.getOrNull(i - 1)
                    val s = spreads.getOrNull(i)
                    p?.left to s?.right
                }
                else -> spreads.getOrNull(i - 1)?.left to null
            }
        }
        RenderSpreadColumns(
            left = staticPair.first,
            right = staticPair.second,
            columns = columns,
            containerHeight = pageHeight,
            contentTopInset = contentTopInset,
            onOpenImage = onOpenImage,
            modifier = Modifier.fillMaxSize(),
        )

        if (turnV != null) {
            val geomNow = currentGeom()
            val corner = turnCornerFor(turnV, geomNow)
            val foldResult = computeFold(geomNow, corner, turnV.touch)
            // 正面两方向都平铺屏内槽位：零折叠帧（foldResult = null）也必须渲染，
            // 完整盖住静态底层（否则起手瞬间闪现下层页）
            // 书脊坐标 → 屏幕坐标
            val toScreen: (Offset) -> Offset = { Offset(it.x + spineScreenX, it.y) }
            // 零折叠帧（A=B）无折痕多边形：正面按完整页面绘制（无裁剪、无阴影）
            val flatPath = foldResult?.let { polygonToPath(it.flatPolygon.map(toScreen)) }
            val shadowLen = bookW * FOLD_SHADOW_FRACTION

            val frontPage: ReaderPage?
            val backPage: ReaderPage?
            var frontAlign = Alignment.CenterStart
            var backAlign = Alignment.CenterEnd
            when {
                columns <= 1 -> {
                    frontPage = spreads.getOrNull(i)?.left
                    backPage = spreads.getOrNull(if (forward) i + 1 else i)?.left
                    frontAlign = Alignment.CenterStart
                    backAlign = Alignment.CenterStart
                }
                forward -> {
                    frontPage = spreads.getOrNull(i)?.right
                    backPage = spreads.getOrNull(i + 1)?.left
                    frontAlign = Alignment.CenterEnd
                    backAlign = Alignment.CenterStart
                }
                else -> {
                    frontPage = spreads.getOrNull(i)?.left
                    backPage = spreads.getOrNull(i - 1)?.right
                    frontAlign = Alignment.CenterStart
                    backAlign = Alignment.CenterEnd
                }
            }

            // ── 层 1：正面静止部分（页矩形 ∩ A 侧半平面）+ 折痕投影阴影 ──
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val clip = flatPath
                        val fold = foldResult
                        if (clip == null) {
                            // 零折叠起始帧：正面槽位先铺纸再画内容（纸只铺被翻页所在
                            // 槽位，对侧槽位的静态页保持可见），完全遮住静态下一页
                            val slotX = if (frontAlign == Alignment.CenterEnd) spineScreenX else 0f
                            drawRect(
                                color = backgroundColor,
                                topLeft = Offset(slotX, 0f),
                                size = Size(bookW, size.height),
                            )
                            this@drawWithContent.drawContent()
                        } else {
                            val mid = toScreen(fold.fold.midPoint)
                            clipPath(clip) {
                                // 纸底必须先铺：正面文字是透明绘制，
                                // 不铺纸会把静态底层的下一页文字透出来（两层文字重叠）
                                drawRect(backgroundColor)
                                this@drawWithContent.drawContent()
                                // 折痕阴影：由折痕向 A 侧渐隐
                                drawRect(
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.18f),
                                            Color.Transparent,
                                        ),
                                        start = mid,
                                        end = mid - fold.fold.normal * shadowLen,
                                    ),
                                )
                            }
                        }
                    },
            ) {
                Box(
                    modifier = Modifier
                        .align(frontAlign)
                        .fillMaxHeight()
                        .width(slotWidthDp),
                ) {
                    if (frontPage != null) {
                        RenderReaderPage(
                            frontPage,
                            pageHeight,
                            onOpenImage,
                            Modifier
                                .fillMaxSize()
                                .pageInsets(contentTopInset),
                        )
                    }
                }
            }

            if (foldResult != null) {
                val flapPath = polygonToPath(foldResult.flapReflected.map(toScreen))
                val midScreen = toScreen(foldResult.fold.midPoint)
                val dragScreen = toScreen(turnV.touch)
                val foldLine = foldResult.fold
                val backMatrix = foldLine.backMatrix(bookW, columns >= 2, turnV.direction)
                val shadowBrush = Brush.linearGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent),
                    start = midScreen,
                    end = dragScreen,
                )
                FoldBackLayer(
                    flapPath = flapPath,
                    backPage = backPage,
                    backAlign = if (columns <= 1) Alignment.TopStart else backAlign,
                    pageHeight = pageHeight,
                    slotWidthDp = slotWidthDp,
                    contentTopInset = contentTopInset,
                    onOpenImage = onOpenImage,
                    backgroundColor = backgroundColor,
                    shadowBrush = shadowBrush,
                    modifier = Modifier.fillMaxSize(),
                    drawTransformedContent = { drawPage ->
                        withTransform({ transform(backMatrix) }) {
                            drawPage()
                        }
                    },
                )
            }
        }
    }
}

/** 仿真翻页背面层（单/双页共用裁剪、纸底与阴影壳，仅几何反射变换按单双页分派）。 */
@Composable
private fun FoldBackLayer(
    flapPath: Path,
    backPage: ReaderPage?,
    backAlign: Alignment,
    pageHeight: Dp,
    slotWidthDp: Dp,
    contentTopInset: Dp,
    onOpenImage: (String) -> Unit,
    backgroundColor: Color,
    shadowBrush: Brush,
    drawTransformedContent: DrawScope.(drawPage: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithContent {
                clipPath(flapPath) {
                    drawRect(backgroundColor)
                    if (backPage != null) {
                        drawTransformedContent { this@drawWithContent.drawContent() }
                    }
                    drawRect(brush = shadowBrush)
                }
            },
    ) {
        if (backPage != null) {
            Box(
                modifier = Modifier
                    .align(backAlign)
                    .fillMaxHeight()
                    .width(slotWidthDp),
            ) {
                RenderReaderPage(
                    backPage,
                    pageHeight,
                    onOpenImage,
                    Modifier
                        .fillMaxSize()
                        .pageInsets(contentTopInset),
                )
            }
        }
    }
}
