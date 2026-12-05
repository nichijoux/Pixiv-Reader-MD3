package com.pixiv.reader.app.download

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import androidx.annotation.ColorInt
import androidx.core.graphics.drawable.IconCompat

/** 进度通知语义色档，区分普通下载、批量下载与等待/扫描态。 */
internal enum class ProgressTone {
    DOWNLOAD,
    BATCH,
    WAITING,
}

/** 终态通知语义色档。 */
internal enum class ResultTone {
    SUCCESS,
    PARTIAL,
    ERROR,
}

/**
 * 下载通知与 Android 16 实况胶囊的图形绘制器：
 * 统一输出紧凑位图（smallIcon 72px / largeIcon 144px），在保持 Live Updates 晋升资格的前提下提供圆形进度环与轨道追踪图标。
 */
internal object DownloadNotificationArt {

    private const val LARGE_SIZE_PX = 144
    private const val SMALL_RING_SIZE_PX = 72
    private const val TRACKER_SIZE_PX = 72
    private const val END_ICON_SIZE_PX = 60
    private const val MIN_VISIBLE_SWEEP_DEG = 8f

    @ColorInt val COLOR_PIXIV_BLUE: Int = 0xFF0096FA.toInt()
    @ColorInt private val COLOR_PIXIV_SKY: Int = 0xFF38BDF8.toInt()
    @ColorInt val COLOR_BATCH_TEAL: Int = 0xFF00897B.toInt()
    @ColorInt private val COLOR_BATCH_CYAN: Int = 0xFF26C6DA.toInt()
    @ColorInt val COLOR_WAITING_AMBER: Int = 0xFFD97706.toInt()
    @ColorInt private val COLOR_WAITING_GOLD: Int = 0xFFF59E0B.toInt()
    @ColorInt val COLOR_SUCCESS_GREEN: Int = 0xFF2E7D32.toInt()
    @ColorInt val COLOR_ERROR_RED: Int = 0xFFD32F2F.toInt()

    private data class RingPalette(
        @ColorInt val discFill: Int,
        @ColorInt val discStroke: Int,
        @ColorInt val trackStroke: Int,
        @ColorInt val arcStart: Int,
        @ColorInt val arcEnd: Int,
        @ColorInt val foreground: Int,
    )

    fun progressSweepAngle(progress: Int): Float {
        val clamped = progress.coerceIn(0, 100)
        return when (clamped) {
            0 -> 0f
            100 -> 360f
            else -> maxOf(MIN_VISIBLE_SWEEP_DEG, clamped * 3.6f)
        }
    }

    /** 为多任务/批量进度条生成轨道里程碑点位（1..99），单任务不加点保持极简。 */
    fun milestonePositions(itemCount: Int): List<Int> = when {
        itemCount <= 1 -> emptyList()
        itemCount <= 6 -> (1 until itemCount)
            .map { (it * 100) / itemCount }
            .distinct()
            .filter { it in 1..99 }
        else -> listOf(25, 50, 75)
    }

    @ColorInt
    fun accentColorFor(tone: ProgressTone): Int = when (tone) {
        ProgressTone.DOWNLOAD -> COLOR_PIXIV_BLUE
        ProgressTone.BATCH -> COLOR_BATCH_TEAL
        ProgressTone.WAITING -> COLOR_WAITING_AMBER
    }

    @ColorInt
    fun accentColorFor(tone: ResultTone): Int = when (tone) {
        ResultTone.SUCCESS -> COLOR_SUCCESS_GREEN
        ResultTone.PARTIAL -> COLOR_WAITING_AMBER
        ResultTone.ERROR -> COLOR_ERROR_RED
    }

    /** 通知栏右侧 48dp 全彩圆形进度环（适配浅色/深色通知卡片背景）。 */
    fun createLargeProgressRing(
        context: Context,
        progress: Int,
        indeterminate: Boolean,
        tone: ProgressTone,
    ): Bitmap = renderSquareBitmap(LARGE_SIZE_PX) { canvas, c ->
        val palette = progressPalette(tone, isNightMode(context))
        canvas.drawCircle(c, c, 68f, fillPaint(palette.discFill))
        canvas.drawCircle(c, c, 67f, strokePaint(palette.discStroke, 2f))

        val ringRadius = 54f
        val ringRect = RectF(c - ringRadius, c - ringRadius, c + ringRadius, c + ringRadius)
        if (indeterminate) {
            // 10 段渐变虚线环配合居中下载箭头表达等待/扫描态
            val segCount = 10
            val segSpan = 360f / segCount
            val arcPaint = strokePaint(palette.arcStart, 9.5f, Paint.Cap.ROUND)
            for (i in 0 until segCount) {
                val alpha = when {
                    i < 3 -> 240
                    i < 6 -> 150
                    else -> 85
                }
                arcPaint.color = withAlpha(palette.arcStart, alpha)
                canvas.drawArc(ringRect, -90f + i * segSpan, 20f, false, arcPaint)
            }
            drawDownloadArrow(canvas, c, c, scale = 1.15f, color = palette.foreground, strokeWidth = 6.5f, withTray = true)
            return@renderSquareBitmap
        }

        canvas.drawCircle(c, c, ringRadius, strokePaint(palette.trackStroke, 10f, Paint.Cap.ROUND))

        val clamped = progress.coerceIn(0, 100)
        val sweep = progressSweepAngle(clamped)
        if (sweep > 0f) {
            val shader = SweepGradient(
                c,
                c,
                intArrayOf(palette.arcStart, palette.arcEnd, palette.arcStart),
                floatArrayOf(0f, 0.72f, 1f),
            ).apply {
                setLocalMatrix(Matrix().apply { setRotate(-90f, c, c) })
            }
            val progressPaint = strokePaint(Color.WHITE, 10f, Paint.Cap.ROUND).apply { this.shader = shader }
            canvas.drawArc(ringRect, -90f, sweep, false, progressPaint)
        }
        drawCenteredPercentage(canvas, c, c, clamped, palette.foreground)
    }

    /**
     * 状态栏实况胶囊单色圆形进度环（smallIcon）：白底多阶透明度，由系统按胶囊/状态栏前景色自动着色。
     */
    fun createStatusBarRingIcon(
        progress: Int,
        indeterminate: Boolean,
    ): IconCompat = IconCompat.createWithBitmap(
        renderSquareBitmap(SMALL_RING_SIZE_PX) { canvas, c ->
            val radius = 28f
            val rect = RectF(c - radius, c - radius, c + radius, c + radius)
            if (indeterminate) {
                val dashPaint = strokePaint(withAlpha(Color.WHITE, 185), 6.5f, Paint.Cap.ROUND)
                for (i in 0 until 4) {
                    canvas.drawArc(rect, -75f + i * 90f, 52f, false, dashPaint)
                }
            } else {
                canvas.drawCircle(c, c, radius, strokePaint(withAlpha(Color.WHITE, 76), 6.5f))
                val sweep = progressSweepAngle(progress)
                if (sweep > 0f) {
                    canvas.drawArc(rect, -90f, sweep, false, strokePaint(Color.WHITE, 6.5f, Paint.Cap.ROUND))
                }
            }
            drawDownloadArrow(canvas, c, c, scale = 0.62f, color = Color.WHITE, strokeWidth = 5f, withTray = false)
        },
    )

    /** Android 16 ProgressStyle 轨道移动追踪徽标（带白描边与下载箭头）。 */
    fun createProgressTrackerIcon(tone: ProgressTone): IconCompat = IconCompat.createWithBitmap(
        renderSquareBitmap(TRACKER_SIZE_PX) { canvas, c ->
            canvas.drawCircle(c, c, 29f, fillPaint(accentColorFor(tone)))
            canvas.drawCircle(c, c, 29f, strokePaint(Color.WHITE, 4f))
            drawDownloadArrow(canvas, c, c, scale = 0.65f, color = Color.WHITE, strokeWidth = 5f, withTray = false)
        },
    )

    /** Android 16 ProgressStyle 轨道终点徽标（柔和圆底 + 完成勾选）。 */
    fun createProgressEndIcon(context: Context, tone: ProgressTone): IconCompat = IconCompat.createWithBitmap(
        renderSquareBitmap(END_ICON_SIZE_PX) { canvas, c ->
            val palette = progressPalette(tone, isNightMode(context))
            canvas.drawCircle(c, c, 25f, fillPaint(palette.discFill))
            canvas.drawCircle(c, c, 24f, strokePaint(palette.arcStart, 3f))
            drawCheckmark(canvas, c, c, scale = 0.56f, color = palette.arcStart, strokeWidth = 4.8f)
        },
    )

    /** 下载终态通知右侧圆形徽标（成功/部分失败/失败）。 */
    fun createResultBadge(context: Context, tone: ResultTone): Bitmap = renderSquareBitmap(LARGE_SIZE_PX) { canvas, c ->
        val palette = resultPalette(tone, isNightMode(context))
        canvas.drawCircle(c, c, 68f, fillPaint(palette.discFill))
        canvas.drawCircle(c, c, 56f, strokePaint(palette.arcStart, 9f))
        when (tone) {
            ResultTone.SUCCESS -> drawCheckmark(canvas, c, c, scale = 1.2f, color = palette.foreground, strokeWidth = 8.5f)
            ResultTone.PARTIAL, ResultTone.ERROR -> drawExclamation(canvas, c, c, color = palette.foreground)
        }
    }

    private inline fun renderSquareBitmap(sizePx: Int, draw: (Canvas, Float) -> Unit): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap), sizePx / 2f)
        return bitmap
    }

    private fun fillPaint(@ColorInt color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }

    private fun strokePaint(
        @ColorInt color: Int,
        width: Float,
        cap: Paint.Cap = Paint.Cap.BUTT,
        join: Paint.Join = Paint.Join.MITER,
    ): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = cap
        strokeJoin = join
        this.color = color
    }

    private fun drawCenteredPercentage(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        percentage: Int,
        @ColorInt color: Int,
    ) {
        val numText = percentage.toString()
        val unitText = "%"
        val boldSans = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        fun textPaint(@ColorInt c: Int, size: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = c
            typeface = boldSans
            textSize = size
            textAlign = Paint.Align.LEFT
        }
        val numPaint = textPaint(color, if (percentage >= 100) 29f else 36f)
        val unitPaint = textPaint(withAlpha(color, 210), if (percentage >= 100) 17f else 20f)
        val numWidth = numPaint.measureText(numText)
        val gap = 1.5f
        val startX = cx - (numWidth + gap + unitPaint.measureText(unitText)) / 2f
        val fm = numPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        canvas.drawText(numText, startX, baseline, numPaint)
        canvas.drawText(unitText, startX + numWidth + gap, baseline - 1f, unitPaint)
    }

    private fun drawDownloadArrow(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        scale: Float,
        @ColorInt color: Int,
        strokeWidth: Float,
        withTray: Boolean,
    ) {
        val paint = strokePaint(color, strokeWidth, Paint.Cap.ROUND, Paint.Join.ROUND)
        val yOffset = if (withTray) -3f * scale else 0f
        val shaftBottom = cy + 9f * scale + yOffset
        canvas.drawLine(cx, cy - 14f * scale + yOffset, cx, shaftBottom, paint)
        val chevron = Path().apply {
            moveTo(cx - 10f * scale, cy + 0.5f * scale + yOffset)
            lineTo(cx, shaftBottom + 1.5f * scale)
            lineTo(cx + 10f * scale, cy + 0.5f * scale + yOffset)
        }
        canvas.drawPath(chevron, paint)
        if (withTray) {
            val trayY = cy + 17f * scale
            canvas.drawLine(cx - 13f * scale, trayY, cx + 13f * scale, trayY, paint)
        }
    }

    private fun drawCheckmark(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        scale: Float,
        @ColorInt color: Int,
        strokeWidth: Float,
    ) {
        val path = Path().apply {
            moveTo(cx - 14f * scale, cy + 1f * scale)
            lineTo(cx - 4f * scale, cy + 11f * scale)
            lineTo(cx + 15f * scale, cy - 10f * scale)
        }
        canvas.drawPath(path, strokePaint(color, strokeWidth, Paint.Cap.ROUND, Paint.Join.ROUND))
    }

    private fun drawExclamation(canvas: Canvas, cx: Float, cy: Float, @ColorInt color: Int) {
        canvas.drawLine(cx, cy - 20f, cx, cy + 4f, strokePaint(color, 9f, Paint.Cap.ROUND))
        canvas.drawCircle(cx, cy + 18f, 5.2f, fillPaint(color))
    }

    private fun ringPalette(
        @ColorInt discFill: Int,
        @ColorInt arcStart: Int,
        @ColorInt arcEnd: Int,
        @ColorInt foreground: Int,
        isNight: Boolean,
        nightTrackAlpha: Int = 68,
    ): RingPalette = RingPalette(
        discFill = discFill,
        discStroke = withAlpha(arcStart, if (isNight) 72 else 56),
        trackStroke = withAlpha(arcStart, if (isNight) nightTrackAlpha else 48),
        arcStart = arcStart,
        arcEnd = arcEnd,
        foreground = foreground,
    )

    private fun progressPalette(tone: ProgressTone, isNight: Boolean): RingPalette = when (tone) {
        ProgressTone.DOWNLOAD -> if (isNight) {
            ringPalette(0xFF142434.toInt(), COLOR_PIXIV_SKY, COLOR_PIXIV_BLUE, 0xFFE0F2FE.toInt(), true)
        } else {
            ringPalette(0xFFEBF6FF.toInt(), COLOR_PIXIV_BLUE, COLOR_PIXIV_SKY, 0xFF00528A.toInt(), false)
        }

        ProgressTone.BATCH -> if (isNight) {
            ringPalette(0xFF11292A.toInt(), COLOR_BATCH_CYAN, COLOR_BATCH_TEAL, 0xFFE0F7FA.toInt(), true)
        } else {
            ringPalette(0xFFE6F7F5.toInt(), COLOR_BATCH_TEAL, COLOR_BATCH_CYAN, 0xFF005B52.toInt(), false)
        }

        ProgressTone.WAITING -> if (isNight) {
            ringPalette(0xFF2D2312.toInt(), COLOR_WAITING_GOLD, COLOR_WAITING_AMBER, 0xFFFEF3C7.toInt(), true, 64)
        } else {
            ringPalette(0xFFFFF8E1.toInt(), COLOR_WAITING_AMBER, COLOR_WAITING_GOLD, 0xFF92400E.toInt(), false)
        }
    }

    private fun resultPalette(tone: ResultTone, isNight: Boolean): RingPalette = when (tone) {
        ResultTone.SUCCESS -> if (isNight) {
            ringPalette(0xFF15291C.toInt(), 0xFF4ADE80.toInt(), 0xFF22C55E.toInt(), 0xFF86EFAC.toInt(), true, 64)
        } else {
            ringPalette(0xFFEAF7EC.toInt(), COLOR_SUCCESS_GREEN, 0xFF43A047.toInt(), COLOR_SUCCESS_GREEN, false)
        }

        ResultTone.PARTIAL -> progressPalette(ProgressTone.WAITING, isNight)

        ResultTone.ERROR -> if (isNight) {
            ringPalette(0xFF31181A.toInt(), 0xFFF87171.toInt(), COLOR_ERROR_RED, 0xFFFCA5A5.toInt(), true, 64)
        } else {
            ringPalette(0xFFFFEBEE.toInt(), COLOR_ERROR_RED, 0xFFE53935.toInt(), COLOR_ERROR_RED, false)
        }
    }

    private fun isNightMode(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    @ColorInt
    private fun withAlpha(@ColorInt color: Int, alpha: Int): Int =
        (alpha.coerceIn(0, 255) shl 24) or (color and 0x00FFFFFF)
}
