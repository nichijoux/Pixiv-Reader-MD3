package com.pixiv.reader.shared.design

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.isSpecified
import kotlin.math.roundToInt

/** 桌面宿主提供同源字体，安卓侧继续交给系统的字体回退和测量。 */
class TabletFonts(
    val language: String,
    val latin: FontFamily,
    val platform: PlatformTextStyle,
    val cjk: (String, FontWeight) -> FontFamily,
)

val LocalTabletFonts = staticCompositionLocalOf<TabletFonts?> { null }

private fun Char.eastAsian() = this in '\u2e80'..'\u31ff' || this in '\u3400'..'\u9fff' ||
    this in '\uac00'..'\ud7a3' || this in '\uf900'..'\ufaff' || this in '\uff01'..'\uffef'

// 扩展 B 及后续汉字和兼容补充区使用代理对，样式边界必须落在完整码点之间。
private fun String.cjkLength(index: Int): Int = when {
    this[index].eastAsian() -> 1
    this[index] !in '\uD840'..'\uD88F' || getOrNull(index + 1)?.isLowSurrogate() != true -> 0
    else -> 2
}

internal fun AnnotatedString.withCjk(family: FontFamily): AnnotatedString = buildAnnotatedString {
    val source = this@withCjk
    append(source)
    val span = SpanStyle(fontFamily = family)
    var index = 0
    while (index < source.length) {
        val start = index
        while (index < source.length) {
            val next = source.text.cjkLength(index)
            if (next == 0) break
            index += next
        }
        if (index > start) addStyle(span, start, index) else index++
    }
}

// Android 按字体 hhea 的上升和下降分别取整。保持原行距、字距、换行及触控区约束，
// 只为平板界面字体对齐首尾基线，不干预用户字体、行内图片或阅读器分页。
private fun Modifier.tabletBaselines(size: TextUnit, cjk: Boolean) = layout { measurable, constraints ->
    val child = measurable.measure(constraints)
    val first = child[FirstBaseline]
    val last = child[LastBaseline]
    if (first == AlignmentLine.Unspecified || last == AlignmentLine.Unspecified) {
        layout(child.width, child.height) { child.placeRelative(0, 0) }
    } else {
        val pixels = size.toPx()
        val ascent = (pixels * if (cjk) 1160f / 1000 else 1900f / 2048).roundToInt()
        val descent = (pixels * if (cjk) 288f / 1000 else 500f / 2048).roundToInt()
        val height = constraints.constrainHeight(ascent + last - first + descent)
        layout(child.width, height) { child.placeRelative(0, ascent - first) }
    }
}

@Composable
fun TabletText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    // Android 交给原生 String 重载测量，避免列表文本额外分配 AnnotatedString。
    if (LocalTabletFonts.current == null) {
        Text(
            text = text, modifier = modifier, color = color, fontSize = fontSize, fontStyle = fontStyle,
            fontWeight = fontWeight, fontFamily = fontFamily, letterSpacing = letterSpacing,
            textDecoration = textDecoration, textAlign = textAlign, lineHeight = lineHeight,
            overflow = overflow, softWrap = softWrap, maxLines = maxLines, minLines = minLines,
            onTextLayout = onTextLayout, style = style,
        )
        return
    }
    TabletText(
        remember(text) { AnnotatedString(text) }, modifier, color, fontSize, fontStyle, fontWeight, fontFamily,
        letterSpacing, textDecoration, textAlign, lineHeight, overflow, softWrap, maxLines, minLines,
        onTextLayout = onTextLayout, style = style,
    )
}

@Composable
fun TabletText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    val fonts = LocalTabletFonts.current
    val family = fontFamily ?: style.fontFamily
    val useTablet = fonts != null && (family == null || family == fonts.latin || family == FontFamily.Default) &&
        text.spanStyles.none { it.item.fontFamily != null }
    val size = if (fontSize.isSpecified) fontSize else style.fontSize
    val weight = fontWeight ?: style.fontWeight ?: FontWeight.Normal
    val language = LocalPreviewLanguage.current ?: fonts?.language
    val cjk = useTablet && remember(text.text) { text.text.indices.any { text.text.cjkLength(it) > 0 } }
    val value = if (cjk && language != null) {
        remember(text, fonts, language, weight) { text.withCjk(fonts.cjk(language, weight)) }
    } else text
    val fixedFont = useTablet && size.isSp && inlineContent.isEmpty() && text.spanStyles.none { it.item.fontSize.isSpecified }
    val leading = if (lineHeight.isSpecified) lineHeight else style.lineHeight
    // 原行距恰好等于字体自然高度时，Skia 再应用一次行距会为每行多取整一个像素。
    val natural = fixedFont && cjk && leading.isSp && with(LocalDensity.current) {
        leading.roundToPx() == (size.toPx() * 1.448f).roundToInt()
    }
    // Skia 只有在宽度确定时才会为较短的首行预留缩进。链接和复制内容仍保留原始字符。
    val width = if (fonts != null && style.textIndent != null) modifier.fillMaxWidth() else modifier
    val placement = if (fixedFont) width.tabletBaselines(size, cjk) else width
    Text(
        text = value, modifier = placement, color = color, fontSize = fontSize, fontStyle = fontStyle,
        fontWeight = fontWeight, fontFamily = if (useTablet) fonts.latin else fontFamily,
        letterSpacing = letterSpacing, textDecoration = textDecoration, textAlign = textAlign,
        lineHeight = if (natural) TextUnit.Unspecified else lineHeight,
        overflow = overflow, softWrap = softWrap, maxLines = maxLines, minLines = minLines,
        inlineContent = inlineContent, onTextLayout = onTextLayout ?: {},
        style = if (useTablet) style.copy(
            platformStyle = fonts.platform,
            lineHeight = if (natural) TextUnit.Unspecified else style.lineHeight,
            lineHeightStyle = style.lineHeightStyle ?: if (cjk) proportionalEdges else fixedEdges,
        ) else style,
    )
}

private val fixedEdges = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
private val proportionalEdges = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.Both)
