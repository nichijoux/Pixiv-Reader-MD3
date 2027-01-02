package com.pixiv.reader.core.comment.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixiv.reader.core.comment.data.EmoteSegment
import com.pixiv.reader.core.comment.data.MENTION_TEXT_SCALE
import com.pixiv.reader.core.comment.data.mentionLabel
import com.pixiv.reader.core.comment.data.encodeEmoteDraft
import com.pixiv.reader.core.comment.data.toDraftText
import kotlin.math.roundToInt

internal class ComposeCommentEditor : CommentEditor {
    @Composable
    override fun Field(
        draft: String,
        onDraftChange: (String) -> Unit,
        hint: String,
        modifier: Modifier,
        mentionName: String?,
        onFieldActivated: () -> Unit,
        onSend: (() -> Unit)?,
    ) {
        EmoteCommentField(draft, onDraftChange, hint, modifier, this, mentionName, onFieldActivated, onSend)
    }

    val requester = FocusRequester()
    var clear: (() -> Unit)? = null
    var field by mutableStateOf(TextFieldValue())

    override fun focus() { requester.requestFocus() }
    override fun blur() { clear?.invoke() }

    fun replace(range: TextRange, piece: String): String {
        val next = field.text.replaceRange(range.min, range.max, piece)
        field = TextFieldValue(next, TextRange(range.min + piece.length))
        return next
    }

    override fun insertEmote(tag: String): String? =
        if (tag in PIXIV_EMOJI_IDS) replace(field.selection, "($tag)") else null
}

private val noOffsets = IntArray(0)

/** 草稿保留协议原文。显示时把表情压成一格，粘贴、光标、选区仍对应原文偏移。 */
internal class DraftDisplay(draft: String, mention: String?, mentionStyle: SpanStyle) : OffsetMapping {
    private val plain = '(' !in draft && (mention.isNullOrEmpty() || !draft.startsWith('@'))
    private val forward = if (plain) noOffsets else IntArray(draft.length + 1)
    // 开头的提及用两个空格包裹，比原始“@昵称 ”至多多一个字符。表情只会缩短显示文本。
    private val reverse = if (plain) noOffsets else IntArray(draft.length + 2)
    private val blocks = mutableListOf<TextRange>()
    val icons = mutableMapOf<Int, String>()
    var mentionEnd = 0
        private set
    val text = if (plain) AnnotatedString(draft) else buildAnnotatedString {
        var offset = 0
        encodeEmoteDraft(draft, PIXIV_EMOJI_IDS.keys, mention).forEach { segment ->
            val raw = segment.toDraftText()
            val end = offset + raw.length
            if (segment !is EmoteSegment.Text) blocks += TextRange(offset, end)
            when (segment) {
                is EmoteSegment.Emote -> {
                    icons[length] = segment.tag
                    withStyle(SpanStyle(fontSize = 20.sp)) { append('\u3000') }
                    for (i in offset + 1..end) forward[i] = length
                    reverse[length] = end
                }
                is EmoteSegment.Mention -> {
                    val shown = "\u2002@${mentionLabel(segment.name)}\u2002"
                    withStyle(mentionStyle) { append(shown) }
                    mentionEnd = length
                    for (i in 1..raw.length) forward[offset + i] = mentionEnd
                    // @昵称 是一个整体，点按时只落到标签起点或末尾。
                    for (i in 1..shown.length) reverse[i] = if (i * 2 < shown.length) offset else end
                }
                is EmoteSegment.Text -> {
                    raw.indices.forEach { i ->
                        forward[offset + i + 1] = length + i + 1
                        reverse[length + i + 1] = offset + i + 1
                    }
                    append(raw)
                }
            }
            offset = end
        }
    }

    override fun originalToTransformed(offset: Int) =
        if (plain) offset.coerceIn(0, text.length) else forward[offset.coerceIn(forward.indices)]
    override fun transformedToOriginal(offset: Int) =
        if (plain) offset.coerceIn(0, text.length) else reverse[offset.coerceIn(0, text.length)]
    fun blockAt(cursor: Int, backward: Boolean) = blocks.firstOrNull {
        if (backward) cursor > it.start && cursor <= it.end else cursor >= it.start && cursor < it.end
    }
}

@Composable
private fun EmoteCommentField(
    draft: String,
    onDraftChange: (String) -> Unit,
    hint: String,
    modifier: Modifier,
    handle: ComposeCommentEditor,
    mentionName: String?,
    onFieldActivated: () -> Unit,
    onSend: (() -> Unit)?,
) {
    val manager = LocalFocusManager.current
    DisposableEffect(handle, manager) {
        handle.clear = { manager.clearFocus() }
        onDispose { handle.clear = null }
    }
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface, fontSize = 16.sp)
    val chip = SpanStyle(color = colors.onSecondaryContainer, fontSize = (16 * MENTION_TEXT_SCALE).sp)
    val present = remember(draft, mentionName, chip) { DraftDisplay(draft, mentionName, chip) }
    val field = if (handle.field.text == draft) handle.field else TextFieldValue(draft, TextRange(draft.length))
    SideEffect { if (handle.field.text != draft) handle.field = field }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(layout, field.selection) {
        val result = layout?.takeIf { it.layoutInput.text == present.text } ?: return@LaunchedEffect
        val caret = result.getCursorRect(present.originalToTransformed(field.selection.end)).left.roundToInt()
        if (caret < scroll.value) scroll.scrollTo(caret)
        else if (caret > scroll.value + scroll.viewportSize - 2) scroll.scrollTo(caret - scroll.viewportSize + 2)
    }
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.CenterStart) {
        val available = maxWidth
        if (field.text.isEmpty()) Text(hint, style = style, color = colors.onSurfaceVariant, maxLines = 1)
        Box(Modifier.horizontalScroll(scroll), contentAlignment = Alignment.CenterStart) {
            BasicTextField(
                value = field,
                onValueChange = {
                    handle.field = it
                    if (draft != it.text) onDraftChange(it.text)
                },
                modifier = Modifier.widthIn(min = available).padding(vertical = 6.dp)
                    .drawBehind {
                        if (present.mentionEnd == 0) return@drawBehind
                        val rendered = layout?.takeIf { it.layoutInput.text == present.text } ?: return@drawBehind
                        val endX = rendered.getCursorRect(present.mentionEnd).left
                        val textSize = (16 * MENTION_TEXT_SCALE).sp.toPx()
                        val top = rendered.firstBaseline - textSize * 1.15f - 3.dp.toPx()
                        val height = textSize * 1.5f + 6.dp.toPx()
                        drawRoundRect(
                            color = colors.secondaryContainer, topLeft = Offset(0f, top),
                            size = Size(endX, height), cornerRadius = CornerRadius(height / 2),
                        )
                    }
                    .focusRequester(handle.requester)
                    .onFocusChanged { if (it.isFocused) onFieldActivated() }
                    .onPreviewKeyEvent { key ->
                        if (key.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        if ((key.isCtrlPressed || key.isMetaPressed) && (key.key == Key.Enter || key.key == Key.NumPadEnter)) {
                            onSend?.invoke()
                            return@onPreviewKeyEvent true
                        }
                        if (!field.selection.collapsed || key.key != Key.Backspace && key.key != Key.Delete) {
                            return@onPreviewKeyEvent false
                        }
                        val block = present.blockAt(field.selection.end, key.key == Key.Backspace)
                            ?: return@onPreviewKeyEvent false
                        onDraftChange(handle.replace(block, ""))
                        true
                    },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend?.invoke() }),
                textStyle = style,
                visualTransformation = VisualTransformation { original ->
                    val display = if (original.text == draft) present else DraftDisplay(original.text, mentionName, chip)
                    TransformedText(display.text, display)
                },
                cursorBrush = SolidColor(colors.primary),
                onTextLayout = { layout = it },
            )
            if (present.icons.isNotEmpty()) layout?.takeIf { it.layoutInput.text == present.text }?.let { result ->
                present.icons.forEach { (index, tag) ->
                    val box = result.getBoundingBox(index)
                    val size = with(density) { box.width.toDp() }
                    PixivEmojiTagImage(tag, tag, Modifier.offset { IntOffset(box.left.roundToInt(), 0) }, size)
                }
            }
        }
    }
}
