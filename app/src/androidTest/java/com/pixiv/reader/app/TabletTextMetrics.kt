package com.pixiv.reader.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import java.io.File

internal data class TabletTextPosition(
    val label: String, val x: Float, val baseline: Float, val width: Int, val lineEnds: String,
    val firstLineLeft: Float,
)

/** 只在固定的离线场景中记录布局和换行。便于区分容器偏移、字体回退与抗锯齿差异。 */
internal fun writeTabletMetrics(file: File, root: SemanticsNode): List<TabletTextPosition> {
    val positions = mutableListOf<TabletTextPosition>()
    val output = StringBuilder("text\tx\ty\twidth\theight\tfont\tlineHeight\tfirstBaseline\tlastBaseline\tlineEnds\n")
    fun visit(node: SemanticsNode) {
        val layouts = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        for (result in layouts) {
            val rect = node.boundsInRoot
            if (rect.isEmpty) continue
            val text = result.layoutInput.text.text.replace(Regex("[\\r\\n\\t]+"), " ")
            val style = result.layoutInput.style
            val ends = (0 until result.lineCount).joinToString(",") { result.getLineEnd(it, visibleEnd = true).toString() }
            positions.add(TabletTextPosition(text, rect.left, rect.top + result.firstBaseline, result.size.width, ends, result.getLineLeft(0)))
            output.appendLine(listOf(
                text, rect.left, rect.top, result.size.width, result.size.height,
                style.fontSize.value, style.lineHeight.value, result.firstBaseline, result.lastBaseline, ends,
            ).joinToString("\t"))
        }
        node.children.forEach(::visit)
    }
    visit(root)
    file.writeText(output.toString())
    return positions
}
