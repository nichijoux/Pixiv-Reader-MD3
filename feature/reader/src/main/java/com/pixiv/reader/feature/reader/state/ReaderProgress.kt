package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.model.percentageAt
import kotlinx.coroutines.flow.MutableStateFlow

internal class ReaderProgress {
    var offset = 0
        private set
    var restoreOffset = 0
        private set
    val percentage = MutableStateFlow(0)
    val visibleOffset = MutableStateFlow(0)

    fun update(document: NovelDocument, anchor: Int, atEnd: Boolean, scrolling: Boolean = false): Boolean {
        val next = anchor.coerceIn(0, document.textLength)
        // 相邻标题可能不足 50 字，目录和翻译跟随可见位置，不能复用持久化阈值。
        visibleOffset.value = next
        // 首行或页首是恢复锚点，读完只改变百分比。抵达或离开末尾不能被滚动阈值吞掉。
        if (scrolling && atEnd == (percentage.value == 100) && kotlin.math.abs(next - offset) < 50) return false
        offset = next
        // 滚动到底时首行可能只露出一部分，重开若对齐首行顶部会误判为未读完。
        restoreOffset = if (atEnd) document.textLength else next
        percentage.value = if (atEnd) 100 else document.percentageAt(next).coerceAtMost(99)
        return true
    }
}
