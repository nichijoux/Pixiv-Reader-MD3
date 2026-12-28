package com.pixiv.reader.desktop

import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.Recomposer

/** 每个跟踪进程只运行一个场景，首帧按各目标函数首次出现的渲染批次分别计数。 */
@OptIn(InternalComposeTracingApi::class)
internal class ComposeTrace(case: String) : CompositionTracer {
    private val targets = when (case) {
        "skeleton", "hidden", "removed" -> listOf("IllustWaterfallSkeleton", "SkeletonBlock")
        "selection" -> listOf("SelectableResults.Card")
        "cards" -> listOf("SelectableResults.Card", "NovelCardLayout")
        "comments", "reply", "draft" -> listOf("CommentListContent", "CommentRow", "CommentItemRow", "CommentInput")
        "pill" -> listOf("PillSegmentedRow", "SegmentedButtonLabel")
        "animation" -> listOf("AnimationPlayer", "UgoiraFrameContent", "ViewerSurface")
        "zoom" -> listOf("DesktopZoom.Page", "ViewerSurface", "ViewerChrome")
        else -> listOf("DownloadScreen", "ExportLinks", "IllustDownloadGrid", "DownloadCardOverlays", "IllustCardLayout", "DownloadProgress")
    }
    private val first = mutableMapOf<String, Int>()
    private val counts = mutableMapOf<String, Int>()
    private var active = false
    private var updates = false
    private var changes = 0L

    init {
        Composer.setTracer(this)
    }

    override fun isTraceInProgress() = active

    override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
        if (!info.startsWith("com.pixiv.reader.")) return
        val name = info.substringBefore(' ')
        val target = targets.firstOrNull { name.endsWith(".$it") } ?: return
        counts[target] = counts.getOrDefault(target, 0) + 1
    }

    override fun traceEventEnd() = Unit

    fun start() {
        first.clear()
        counts.clear()
        updates = false
        active = true
    }

    fun endFrame() {
        if (!active || updates) return
        counts.forEach { (target, count) -> first.putIfAbsent(target, count) }
        counts.clear()
    }

    private fun changeCount() = Recomposer.runningRecomposers.value.single().changeCount

    fun beginUpdates() {
        check(first.keys.containsAll(targets)) { "首帧缺少跟踪目标，检查编译器跟踪开关及函数名 ${targets - first.keys}" }
        counts.clear()
        changes = changeCount()
        updates = true
    }

    fun finish(stats: MutableMap<String, Number>) {
        active = false
        for (target in targets) {
            stats["first.$target"] = first.getValue(target)
            stats["repeat.$target"] = counts.getOrDefault(target, 0)
        }
        // changeCount 统计整个场景应用变更的批次，不能按函数或列表项分摊。
        stats["repeat.changes"] = changeCount() - changes
    }
}
