package com.pixiv.reader.testing

/** 两端直接编译同一组服务端顺序和游标。隐藏项与重复项都占用榜单位置。 */
object FeedSamples {
    data class Row(
        val id: Long,
        val adult: Boolean = false,
        val ai: Boolean = false,
        val muted: Boolean = false,
        val author: Long = 8,
        val tags: List<String> = emptyList(),
    )

    val hidden = listOf(Row(1, adult = true), Row(2, ai = true), Row(3, muted = true))
    val firstVisible = listOf(Row(4), Row(4), Row(5, ai = true), Row(6))
    val last = listOf(Row(4), Row(7))
    val refresh = listOf(Row(8))
    val missingSlots = listOf(null, Row(0), Row(41), Row(41), null)
    val missingTail = listOf(Row(-1), null, Row(42), Row(41))
    val missingIds = listOf(41L, 42L)
    val missingRanks = listOf(3, 8)
    val ranks = listOf(4, 7, 9)
    val expected = listOf(4L, 6L, 7L)
    val cursors = listOf(null, "a", "b")
    val filtered = listOf(Row(9, author = 77), Row(10, tags = listOf("  CLOUD ")))
}
