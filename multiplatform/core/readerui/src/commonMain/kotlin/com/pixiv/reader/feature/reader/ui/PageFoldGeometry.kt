package com.pixiv.reader.feature.reader.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import kotlin.math.hypot

// 折页几何（书脊坐标系）：书脊 x=0，右页 [0,W]×[0,H]，左页 [-W,0]×[0,H]。
// 折痕为拖动点 A 与角点 B 的垂直平分线，A 侧为正面静止区，B 侧沿折痕反射为背面翻起区；
// 屏幕坐标由渲染层叠加 spineScreenX（双页 = W，单页 = 0）。

/** |A-B| 低于此值（px）视为静止未折叠。 */
internal const val FOLD_NULL_DISTANCE = 0.5f

/** |A-B| 最小距离（px），低于此值沿 AB 推开以防垂直平分线退化。 */
internal const val MIN_DRAG_DISTANCE = 1f

internal enum class TurnDirection { FORWARD, BACKWARD }

internal fun Float.isFinite(): Boolean = !isNaN() && !isInfinite()

internal fun Offset.isFinite(): Boolean = x.isFinite() && y.isFinite()

internal data class BookGeometry(val pageWidth: Float, val pageHeight: Float)

internal data class FoldLine(
    val midPoint: Offset,
    val normal: Offset,
)

// 背面先从阅读位置映回纸张正面，再沿屏幕折痕反射。单页回看直接反射当前页。
internal fun FoldLine.backMatrix(pageWidth: Float, dualPage: Boolean, direction: TurnDirection): Matrix {
    val spine = if (dualPage) pageWidth else 0f
    val mirror = dualPage || direction == TurnDirection.FORWARD
    val originX = when {
        dualPage -> 2f * spine
        mirror -> pageWidth
        else -> 0f
    }
    val origin = reflectAcrossFold(Offset(originX, 0f), midPoint + Offset(spine, 0f), normal.x, normal.y)
    val sign = if (mirror) -1f else 1f
    // 反射的线性部分为 I - 2nnᵀ，平移量为原点的像。
    return Matrix().apply {
        this[0, 0] = sign * (1f - 2f * normal.x * normal.x)
        this[0, 1] = sign * (-2f * normal.x * normal.y)
        this[1, 0] = -2f * normal.x * normal.y
        this[1, 1] = 1f - 2f * normal.y * normal.y
        this[3, 0] = origin.x
        this[3, 1] = origin.y
    }
}

// 单页手指行程只有一页宽，双页可跨越整本书。纵向位移仅影响折痕。
internal fun shouldCompleteTurn(
    direction: TurnDirection,
    horizontalDelta: Float,
    viewportWidth: Float,
    velocityX: Float,
    flingThreshold: Float,
): Boolean {
    val sign = if (direction == TurnDirection.FORWARD) -1f else 1f
    if (viewportWidth <= 0f || horizontalDelta * sign <= 0f) return false
    if (kotlin.math.abs(velocityX) >= flingThreshold) return velocityX * sign > 0f
    return horizontalDelta * sign >= viewportWidth / 2f
}

/** 折叠结果（书脊坐标）；[progress] 为 |A-B|/2W 归一化进度。 */
internal data class FoldResult(
    val fold: FoldLine,
    val flatPolygon: List<Offset>,
    val flapPolygon: List<Offset>,
    val flapReflected: List<Offset>,
    val progress: Float,
)

internal fun turnCorner(geom: BookGeometry, direction: TurnDirection, topCorner: Boolean): Offset =
    Offset(
        x = if (direction == TurnDirection.FORWARD) geom.pageWidth else -geom.pageWidth,
        y = if (topCorner) 0f else geom.pageHeight,
    )

internal fun clampDragPoint(geom: BookGeometry, corner: Offset, touch: Offset): Offset {
    var x = touch.x.coerceIn(-geom.pageWidth, geom.pageWidth)
    var y = touch.y.coerceIn(0f, geom.pageHeight)
    val dx = x - corner.x
    val dy = y - corner.y
    val d = hypot(dx, dy)
    if (d < MIN_DRAG_DISTANCE) {
        // A≈B 时垂直平分线退化：重合时沿指向书脊方向推开
        val ux = if (d > 0f) dx / d else -signOf(corner.x)
        val uy = if (d > 0f) dy / d else 0f
        x = corner.x + ux * MIN_DRAG_DISTANCE
        y = corner.y + uy * MIN_DRAG_DISTANCE
    }
    return Offset(x, y)
}

/** 符号函数（0 归一为 +1），用于角点重合时回退至指向书脊方向。 */
private fun signOf(v: Float): Float = if (v < 0f) -1f else 1f

internal fun computeFold(geom: BookGeometry, corner: Offset, touch: Offset): FoldResult? {
    val w = geom.pageWidth
    val h = geom.pageHeight
    val abX = corner.x - touch.x
    val abY = corner.y - touch.y
    val dist = hypot(abX, abY)
    if (!dist.isFinite() || dist < FOLD_NULL_DISTANCE) return null
    val nx = abX / dist
    val ny = abY / dist
    if (!nx.isFinite() || !ny.isFinite()) return null
    val mid = Offset((touch.x + corner.x) / 2f, (touch.y + corner.y) / 2f)



    val pageRect = if (corner.x >= 0f) {
        listOf(Offset(0f, 0f), Offset(w, 0f), Offset(w, h), Offset(0f, h))
    } else {
        listOf(Offset(-w, 0f), Offset(0f, 0f), Offset(0f, h), Offset(-w, h))
    }

    // 半平面判定：s(X) = N·(X - M)，A 侧 s<0（正面），B 侧 s>0（翻起）
    fun side(p: Offset): Float = nx * (p.x - mid.x) + ny * (p.y - mid.y)

    val flat = clipPolygonHalfPlane(pageRect, ::side, keepNonPositive = true)
    val flap = clipPolygonHalfPlane(pageRect, ::side, keepNonPositive = false)
    val flapReflected = flap.map { reflectAcrossFold(it, mid, nx, ny) }

    val fold = FoldLine(
        midPoint = mid,
        normal = Offset(nx, ny),
    )
    val progress = (dist / (2f * w)).coerceIn(0f, 1f)
    return FoldResult(
        fold = fold,
        flatPolygon = flat,
        flapPolygon = flap,
        flapReflected = flapReflected,
        progress = progress,
    )
}

internal fun reflectAcrossFold(p: Offset, mid: Offset, nx: Float, ny: Float): Offset {
    val s = nx * (p.x - mid.x) + ny * (p.y - mid.y)
    return Offset(p.x - 2f * s * nx, p.y - 2f * s * ny)
}

/** Sutherland–Hodgman 凸多边形单边半平面裁剪。 */
internal fun clipPolygonHalfPlane(
    poly: List<Offset>,
    side: (Offset) -> Float,
    keepNonPositive: Boolean,
): List<Offset> {
    if (poly.isEmpty()) return emptyList()
    val out = mutableListOf<Offset>()
    for (i in poly.indices) {
        val cur = poly[i]
        val next = poly[(i + 1) % poly.size]
        val sc = side(cur)
        val sn = side(next)
        val curIn = if (keepNonPositive) sc <= 0f else sc >= 0f
        val nextIn = if (keepNonPositive) sn <= 0f else sn >= 0f
        if (curIn) out += cur
        if (curIn != nextIn) {
            val t = sc / (sc - sn)
            out += Offset(cur.x + (next.x - cur.x) * t, cur.y + (next.y - cur.y) * t)
        }
    }
    return out
}

internal fun polygonToPath(poly: List<Offset>): Path = Path().apply {
    if (poly.isEmpty()) return@apply
    moveTo(poly.first().x, poly.first().y)
    for (i in 1 until poly.size) lineTo(poly[i].x, poly[i].y)
    close()
}
