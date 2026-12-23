package com.pixiv.reader.feature.reader.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun ReaderSearchPanel(
    query: String,
    onQueryChange: (String) -> Unit,
    pending: Boolean,
    matchCount: Int,
    searchIndex: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    themeColors: ReaderThemeColors,
    enabled: Boolean,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(enabled) {
        if (enabled) focusRequester.requestFocus()
    }
    val iconColors = IconButtonDefaults.iconButtonColors(
        contentColor = themeColors.text,
        disabledContentColor = themeColors.text.copy(alpha = 0.38f),
    )
    ReaderPanelSurface(themeColors) {
        Column(Modifier.padding(horizontal = Spacing.md).padding(top = Spacing.sm)) {
            PixivTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                placeholder = stringResource(Res.string.reader_search_placeholder),
                showClear = true,
                focusRequester = focusRequester,
                shape = AppShapes.pill,
                containerColor = themeColors.divider.copy(alpha = 0.28f),
                textColor = themeColors.text,
                placeholderColor = themeColors.secondary,
                focusedBorderColor = themeColors.secondary,
                unfocusedBorderColor = themeColors.divider,
                cursorColor = themeColors.text,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (pending) {
                    LinearProgressIndicator(
                        modifier = Modifier.weight(1f),
                        color = themeColors.secondary,
                        trackColor = themeColors.divider,
                    )
                } else {
                    Text(
                        text = when {
                            query.isBlank() -> stringResource(Res.string.reader_search_prompt)
                            matchCount == 0 -> stringResource(Res.string.reader_search_empty)
                            searchIndex >= 0 -> stringResource(Res.string.reader_search_position, searchIndex + 1, matchCount)
                            else -> stringResource(Res.string.reader_search_total, matchCount)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = themeColors.secondary,
                        modifier = Modifier.weight(1f),
                    )
                }
                IconButton(onClick = onPrev, enabled = enabled && searchIndex > 0, colors = iconColors) {
                    Icon(Icons.Filled.ArrowUpward, stringResource(Res.string.reader_search_previous_match))
                }
                IconButton(
                    onClick = onNext,
                    enabled = enabled && searchIndex in 0 until matchCount - 1,
                    colors = iconColors,
                ) {
                    Icon(Icons.Filled.ArrowDownward, stringResource(Res.string.reader_search_next_match))
                }
            }
        }
    }
}
