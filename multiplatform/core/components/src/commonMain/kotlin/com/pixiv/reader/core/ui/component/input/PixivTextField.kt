package com.pixiv.reader.core.ui.component.input

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

/**
 * 全 App 统一输入框：Tonal 填底 + 柔和圆角 + 聚焦柔描边 + 外置静态标签，
 * 取代各处样式不一的裸 `OutlinedTextField` / `TextField`。
 */
@Composable
fun PixivTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    supportingText: String? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    shape: Shape = AppShapes.card,
    showClear: Boolean = false,
    isPassword: Boolean = false,
    focusRequester: FocusRequester? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = if (isPassword) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    containerColor: Color = Color.Unspecified,
    textColor: Color = Color.Unspecified,
    placeholderColor: Color = Color.Unspecified,
    focusedBorderColor: Color = Color.Unspecified,
    unfocusedBorderColor: Color = Color.Unspecified,
    cursorColor: Color = Color.Unspecified,
) {
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    var passwordVisible by remember(isPassword) { mutableStateOf(false) }

    val resolvedContainer = if (containerColor != Color.Unspecified) containerColor else colorScheme.surfaceContainerHighest
    val resolvedText = if (textColor != Color.Unspecified) textColor else colorScheme.onSurface
    val resolvedPlaceholder = if (placeholderColor != Color.Unspecified) placeholderColor else colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
    val resolvedCursor = if (cursorColor != Color.Unspecified) cursorColor else colorScheme.primary
    val targetBorder = when {
        isError -> colorScheme.error
        focused -> if (focusedBorderColor != Color.Unspecified) focusedBorderColor else colorScheme.primary
        else -> if (unfocusedBorderColor != Color.Unspecified) unfocusedBorderColor else colorScheme.outlineVariant.copy(alpha = 0.35f)
    }
    val borderColor by animateColorAsState(targetValue = targetBorder, label = "pixivFieldBorder")
    val borderWidth = if (focused || isError) 1.5.dp else 0.5.dp

    val canClear = showClear && value.isNotEmpty()
    val effectiveTrailing: (@Composable () -> Unit)? = trailingIcon ?: if (isPassword || canClear) {
        {
            if (canClear) {
                IconButton(
                    onClick = {
                        passwordVisible = false
                        onValueChange("")
                    },
                    enabled = enabled,
                    modifier = Modifier.size(Sizes.s36),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(Res.string.select_mode_clear),
                        tint = resolvedPlaceholder,
                        modifier = Modifier.size(Sizes.s18),
                    )
                }
            }
            if (isPassword) {
                IconButton(
                    onClick = { passwordVisible = !passwordVisible },
                    enabled = enabled,
                    modifier = Modifier.size(Sizes.s36),
                ) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = stringResource(
                            if (passwordVisible) Res.string.text_field_hide else Res.string.text_field_show,
                        ),
                        tint = resolvedPlaceholder,
                        modifier = Modifier.size(Sizes.s18),
                    )
                }
            }
        }
    } else null

    val fieldInput: @Composable (Modifier) -> Unit = { inputMod ->
        val selectionColors = remember(resolvedCursor) {
            TextSelectionColors(handleColor = resolvedCursor, backgroundColor = resolvedCursor.copy(alpha = 0.24f))
        }
        CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = inputMod.then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
                enabled = enabled,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = if (enabled) resolvedText else resolvedText.copy(alpha = 0.5f),
                ),
                singleLine = singleLine,
                minLines = minLines,
                maxLines = maxLines,
                visualTransformation = if (isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                interactionSource = interactionSource,
                cursorBrush = SolidColor(resolvedCursor),
                decorationBox = { innerTextField ->
                    val startPad = if (leadingIcon != null) Spacing.smPlus else Spacing.md
                    val endPad = if (effectiveTrailing != null) Spacing.xs else Spacing.md
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .clip(shape)
                            .background(if (enabled) resolvedContainer else resolvedContainer.copy(alpha = 0.6f))
                            .then(
                                if (borderColor.alpha > 0f) Modifier.border(borderWidth, borderColor, shape) else Modifier,
                            )
                            .padding(start = startPad, end = endPad, top = Spacing.sm, bottom = Spacing.sm),
                        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        if (leadingIcon != null) {
                            CompositionLocalProvider(LocalContentColor provides resolvedPlaceholder) {
                                leadingIcon()
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = if (singleLine) 2.dp else 4.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (value.isEmpty() && !placeholder.isNullOrEmpty()) {
                                Text(
                                    text = placeholder,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = resolvedPlaceholder,
                                    maxLines = if (singleLine) 1 else maxLines,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                        if (effectiveTrailing != null) {
                            CompositionLocalProvider(LocalContentColor provides resolvedPlaceholder) {
                                effectiveTrailing()
                            }
                        }
                    }
                },
            )
        }
    }

    if (label == null && supportingText == null) {
        fieldInput(modifier)
    } else {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            if (!label.isNullOrEmpty()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isError) colorScheme.error else colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 2.dp),
                )
            }
            fieldInput(Modifier.fillMaxWidth())
            if (!supportingText.isNullOrEmpty()) {
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) colorScheme.error else colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 2.dp),
                )
            }
        }
    }
}
