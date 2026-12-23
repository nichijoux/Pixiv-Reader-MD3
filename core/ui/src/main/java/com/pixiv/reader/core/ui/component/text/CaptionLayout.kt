package com.pixiv.reader.core.ui.component.text

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import com.pixiv.reader.core.ui.theme.Spacing

/** 插画、小说详情共用简介的排版、截断和翻译操作位置。 */
@Composable
fun CaptionLayout(
    caption: String,
    expandableIntro: Boolean,
    style: TextStyle,
    expandLabel: String,
    collapseLabel: String,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenUrl: ((String) -> Unit)? = null,
    actions: @Composable (CaptionExpandToggle?, Modifier) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var truncated by remember { mutableStateOf(false) }
    val clamped = expandableIntro && !expanded
    HtmlCaptionText(
        html = caption,
        style = style.copy(textIndent = TextIndent(firstLine = 2.em)),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (clamped) 6 else Int.MAX_VALUE,
        overflow = if (clamped) TextOverflow.Ellipsis else TextOverflow.Clip,
        modifier = Modifier
            .padding(top = Spacing.mdPlus)
            .animateContentSize(),
        onTextLayout = { layout: TextLayoutResult ->
            // 仅截断态检测溢出（展开后 maxLines 为无限，hasVisualOverflow 恒为 false）
            if (clamped) truncated = layout.hasVisualOverflow
        },
        onOpenIllust = onOpenIllust,
        onOpenNovel = onOpenNovel,
        onOpenUser = onOpenUser,
        onOpenUrl = onOpenUrl,
    )
    val toggle = if (expandableIntro && (truncated || expanded)) {
        CaptionExpandToggle(expanded, expandLabel, collapseLabel) { expanded = !expanded }
    } else null
    actions(toggle, Modifier.padding(top = Spacing.smPlus))
}
