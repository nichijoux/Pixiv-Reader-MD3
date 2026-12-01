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
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(LARGE_SIZE_PX, LARGE_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val isNight = isNightMode(context)
        val palette = progressPalette(tone, isNight)
        val cx = LARGE_SIZE_PX / 2f
        val cy = LARGE_SIZE_PX / 2f

        val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = palette.discFill
        }
        canvas.drawCircle(cx, cy, 68f, discPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = palette.discStroke
        }
        canvas.drawCircle(cx, cy, 67f, borderPaint)

        val ringRadius = 54f
        val ringRect = RectF(cx - ringRadius, cy - ringRadius, cx + ringRadius, cy + ringRadius)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 10f
            strokeCap = Paint.Cap.ROUND
            color = palette.trackStroke
        }

        if (indeterminate) {
            // 10 段渐变虚线环配合居中下载箭头表达等待/扫描态
            val segCount = 10
            val segSpan = 360f / segCount
            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 9.5f
                strokeCap = Paint.Cap.ROUND
            }
            for (i in 0 until segCount) {
                val alpha = when {
                    i < 3 -> 240
                    i < 6 -> 150
                    else -> 85
                }
                arcPaint.color = withAlpha(palette.arcStart, alpha)
                canvas.drawArc(ringRect, -90f + i * segSpan, 20f, false, arcPaint)
            }
            drawDownloadArrow(
                canvas = canvas,
                cx = cx,
                cy = cy,
                scale = 1.15f,
                color = palette.foreground,
                strokeWidth = 6.5f,
                withTray = true,
            )
            return bitmap
        }

        canvas.drawCircle(cx, cy, ringRadius, trackPaint)

        val clamped = progress.coerceIn(0, 100)
        val sweep = progressSweepAngle(clamped)
        if (sweep > 0f) {
            val shader = SweepGradient(
                cx,
                cy,
                intArrayOf(palette.arcStart, palette.arcEnd, palette.arcStart),
                floatArrayOf(0f, 0.72f, 1f),
            ).apply {
                val matrix = Matrix()
                matrix.setRotate(-90f, cx, cy)
                setLocalMatrix(matrix)
            }
            val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 10f
                strokeCap = Paint.Cap.ROUND
                this.shader = shader
            }
            canvas.drawArc(ringRect, -90f, sweep, false, progressPaint)
        }

        drawCenteredPercentage(canvas, cx, cy, clamped, palette.foreground)
        return bitmap
    }

    /**
     * 状态栏实况胶囊单色圆形进度环（smallIcon）：白底多阶透明度，由系统按胶囊/状态栏前景色自动着色。
     */
    fun createStatusBarRingIcon(
        progress: Int,
        indeterminate: Boolean,
    ): IconCompat {
        val bitmap = Bitmap.createBitmap(SMALL_RING_SIZE_PX, SMALL_RING_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = SMALL_RING_SIZE_PX / 2f
        val cy = SMALL_RING_SIZE_PX / 2f
        val radius = 28f
        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)

        if (indeterminate) {
            val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 6.5f
                strokeCap = Paint.Cap.ROUND
                color = withAlpha(Color.WHITE, 185)
            }
            for (i in 0 until 4) {
                canvas.drawArc(rect, -75f + i * 90f, 52f, false, dashPaint)
            }
        } else {
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 6.5f
                color = withAlpha(Color.WHITE, 76)
            }
            canvas.drawCircle(cx, cy, radius, trackPaint)

            val sweep = progressSweepAngle(progress)
            if (sweep > 0f) {
                val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 6.5f
                    strokeCap = Paint.Cap.ROUND
                    color = Color.WHITE
                }
                canvas.drawArc(rect, -90f, sweep, false, arcPaint)
            }
        }

        drawDownloadArrow(
            canvas = canvas,
            cx = cx,
            cy = cy,
            scale = 0.62f,
            color = Color.WHITE,
            strokeWidth = 5f,
            withTray = false,
        )
        return IconCompat.createWithBitmap(bitmap)
    }

    /** Android 16 ProgressStyle 轨道移动追踪徽标（带白描边与下载箭头）。 */
    fun createProgressTrackerIcon(tone: ProgressTone): IconCompat {
        val bitmap = Bitmap.createBitmap(TRACKER_SIZE_PX, TRACKER_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = TRACKER_SIZE_PX / 2f
        val cy = TRACKER_SIZE_PX / 2f
        val accent = accentColorFor(tone)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = accent
        }
        canvas.drawCircle(cx, cy, 29f, fillPaint)

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = Color.WHITE
        }
        canvas.drawCircle(cx, cy, 29f, haloPaint)

        drawDownloadArrow(
            canvas = canvas,
            cx = cx,
            cy = cy,
            scale = 0.65f,
            color = Color.WHITE,
            strokeWidth = 5f,
            withTray = false,
        )
        return IconCompat.createWithBitmap(bitmap)
    }

    /** Android 16 ProgressStyle 轨道终点徽标（柔和圆底 + 完成勾选）。 */
    fun createProgressEndIcon(context: Context, tone: ProgressTone): IconCompat {
        val bitmap = Bitmap.createBitmap(END_ICON_SIZE_PX, END_ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = END_ICON_SIZE_PX / 2f
        val cy = END_ICON_SIZE_PX / 2f
        val palette = progressPalette(tone, isNightMode(context))

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = palette.discFill
        }
        canvas.drawCircle(cx, cy, 25f, fillPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = palette.arcStart
        }
        canvas.drawCircle(cx, cy, 24f, strokePaint)

        drawCheckmark(canvas, cx, cy, scale = 0.56f, color = palette.arcStart, strokeWidth = 4.8f)
        return IconCompat.createWithBitmap(bitmap)
    }

    /** 下载终态通知右侧圆形徽标（成功/部分失败/失败）。 */
    fun createResultBadge(context: Context, tone: ResultTone): Bitmap {
        val bitmap = Bitmap.createBitmap(LARGE_SIZE_PX, LARGE_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = LARGE_SIZE_PX / 2f
        val cy = LARGE_SIZE_PX / 2f
        val palette = resultPalette(tone, isNightMode(context))

        val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = palette.discFill
        }
        canvas.drawCircle(cx, cy, 68f, discPaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 9f
            color = palette.arcStart
        }
        canvas.drawCircle(cx, cy, 56f, ringPaint)

        when (tone) {
            ResultTone.SUCCESS -> drawCheckmark(canvas, cx, cy, scale = 1.2f, color = palette.foreground, strokeWidth = 8.5f)
            ResultTone.PARTIAL, ResultTone.ERROR -> drawExclamation(canvas, cx, cy, color = palette.foreground)
        }
        return bitmap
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
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = if (percentage >= 100) 29f else 36f
            textAlign = Paint.Align.LEFT
        }
        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = withAlpha(color, 210)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = if (percentage >= 100) 17f else 20f
            textAlign = Paint.Align.LEFT
        }

        val numWidth = numPaint.measureText(numText)
        val unitWidth = unitPaint.measureText(unitText)
        val gap = 1.5f
        val startX = cx - (numWidth + gap + unitWidth) / 2f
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
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.color = color
        }
        val yOffset = if (withTray) -3f * scale else 0f
        val shaftTop = cy - 14f * scale + yOffset
        val shaftBottom = cy + 9f * scale + yOffset
        canvas.drawLine(cx, shaftTop, cx, shaftBottom, paint)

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
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.color = color
        }
        val path = Path().apply {
            moveTo(cx - 14f * scale, cy + 1f * scale)
            lineTo(cx - 4f * scale, cy + 11f * scale)
            lineTo(cx + 15f * scale, cy - 10f * scale)
        }
        canvas.drawPath(path, paint)
    }

    private fun drawExclamation(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        @ColorInt color: Int,
    ) {
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 9f
            strokeCap = Paint.Cap.ROUND
            this.color = color
        }
        canvas.drawLine(cx, cy - 20f, cx, cy + 4f, strokePaint)

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
        }
        canvas.drawCircle(cx, cy + 18f, 5.2f, dotPaint)
    }

    private fun progressPalette(tone: ProgressTone, isNight: Boolean): RingPalette = when (tone) {
        ProgressTone.DOWNLOAD -> if (isNight) {
            RingPalette(
                discFill = 0xFF142434.toInt(),
                discStroke = withAlpha(COLOR_PIXIV_SKY, 72),
                trackStroke = withAlpha(COLOR_PIXIV_SKY, 68),
                arcStart = COLOR_PIXIV_SKY,
                arcEnd = COLOR_PIXIV_BLUE,
                foreground = 0xFFE0F2FE.toInt(),
            )
        } else {
            RingPalette(
                discFill = 0xFFEBF6FF.toInt(),
                discStroke = withAlpha(COLOR_PIXIV_BLUE, 56),
                trackStroke = withAlpha(COLOR_PIXIV_BLUE, 48),
                arcStart = COLOR_PIXIV_BLUE,
                arcEnd = COLOR_PIXIV_SKY,
                foreground = 0xFF00528A.toInt(),
            )
        }

        ProgressTone.BATCH -> if (isNight) {
            RingPalette(
                discFill = 0xFF11292A.toInt(),
                discStroke = withAlpha(COLOR_BATCH_CYAN, 72),
                trackStroke = withAlpha(COLOR_BATCH_CYAN, 68),
                arcStart = COLOR_BATCH_CYAN,
                arcEnd = COLOR_BATCH_TEAL,
                foreground = 0xFFE0F7FA.toInt(),
            )
        } else {
            RingPalette(
                discFill = 0xFFE6F7F5.toInt(),
                discStroke = withAlpha(COLOR_BATCH_TEAL, 56),
                trackStroke = withAlpha(COLOR_BATCH_TEAL, 48),
                arcStart = COLOR_BATCH_TEAL,
                arcEnd = COLOR_BATCH_CYAN,
                foreground = 0xFF005B52.toInt(),
            )
        }

        ProgressTone.WAITING -> if (isNight) {
            RingPalette(
                discFill = 0xFF2D2312.toInt(),
                discStroke = withAlpha(COLOR_WAITING_GOLD, 72),
                trackStroke = withAlpha(COLOR_WAITING_GOLD, 64),
                arcStart = COLOR_WAITING_GOLD,
                arcEnd = COLOR_WAITING_AMBER,
                foreground = 0xFFFEF3C7.toInt(),
            )
        } else {
            RingPalette(
                discFill = 0xFFFFF8E1.toInt(),
                discStroke = withAlpha(COLOR_WAITING_AMBER, 56),
                trackStroke = withAlpha(COLOR_WAITING_AMBER, 48),
                arcStart = COLOR_WAITING_AMBER,
                arcEnd = COLOR_WAITING_GOLD,
                foreground = 0xFF92400E.toInt(),
            )
        }
    }

    private fun resultPalette(tone: ResultTone, isNight: Boolean): RingPalette = when (tone) {
        ResultTone.SUCCESS -> if (isNight) {
            RingPalette(
                discFill = 0xFF15291C.toInt(),
                discStroke = withAlpha(0xFF4ADE80.toInt(), 72),
                trackStroke = withAlpha(0xFF4ADE80.toInt(), 64),
                arcStart = 0xFF4ADE80.toInt(),
                arcEnd = 0xFF22C55E.toInt(),
                foreground = 0xFF86EFAC.toInt(),
            )
        } else {
            RingPalette(
                discFill = 0xFFEAF7EC.toInt(),
                discStroke = withAlpha(COLOR_SUCCESS_GREEN, 56),
                trackStroke = withAlpha(COLOR_SUCCESS_GREEN, 48),
                arcStart = COLOR_SUCCESS_GREEN,
                arcEnd = 0xFF43A047.toInt(),
                foreground = COLOR_SUCCESS_GREEN,
            )
        }

        ResultTone.PARTIAL -> progressPalette(ProgressTone.WAITING, isNight)

        ResultTone.ERROR -> if (isNight) {
            RingPalette(
                discFill = 0xFF31181A.toInt(),
                discStroke = withAlpha(0xFFF87171.toInt(), 72),
                trackStroke = withAlpha(0xFFF87171.toInt(), 64),
                arcStart = 0xFFF87171.toInt(),
                arcEnd = COLOR_ERROR_RED,
                foreground = 0xFFFCA5A5.toInt(),
            )
        } else {
            RingPalette(
                discFill = 0xFFFFEBEE.toInt(),
                discStroke = withAlpha(COLOR_ERROR_RED, 56),
                trackStroke = withAlpha(COLOR_ERROR_RED, 48),
                arcStart = COLOR_ERROR_RED,
                arcEnd = 0xFFE53935.toInt(),
                foreground = COLOR_ERROR_RED,
            )
        }
    }

    private fun isNightMode(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    @ColorInt
    private fun withAlpha(@ColorInt color: Int, alpha: Int): Int =
        (alpha.coerceIn(0, 255) shl 24) or (color and 0x00FFFFFF)
}
