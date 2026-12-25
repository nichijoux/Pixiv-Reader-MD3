package com.pixiv.reader.core.common.media

/** ugoira 帧延时不均，用累计 pts 表达变速帧；延时 ≤0 按 1ms 兜底防 pts 不增导致丢帧。 */
fun buildFramePresentationTimesUs(delaysMs: IntArray): LongArray {
    val pts = LongArray(delaysMs.size)
    var acc = 0L
    for (i in delaysMs.indices) {
        pts[i] = acc * 1000L
        acc += delaysMs[i].coerceAtLeast(1)
    }
    return pts
}

// GIF 以累计时间换算百分之一秒。逐帧取整会使大量短帧的总时长漂移。
class FrameTimeline(delaysMs: IntArray) {
    val startsUs = buildFramePresentationTimesUs(delaysMs)
    val durationUs = if (delaysMs.isEmpty()) 0L else startsUs.last() + delaysMs.last().coerceAtLeast(1) * 1000L

    private fun endUs(index: Int) = startsUs.getOrNull(index + 1) ?: durationUs

    fun lengthUs(index: Int) = endUs(index) - startsUs[index]

    fun gifCentiseconds(index: Int): Int {
        fun rounded(us: Long) = (us + 5000L) / 10_000L
        return (rounded(endUs(index)) - rounded(startsUs[index])).coerceIn(1L, 65535L).toInt()
    }
}
