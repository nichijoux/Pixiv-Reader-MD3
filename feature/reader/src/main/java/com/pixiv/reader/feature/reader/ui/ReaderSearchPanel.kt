package com.pixiv.reader.feature.reader.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.reader.R

@Composable
internal fun ReaderSearchPanel(
    query: String,
    onQueryChange: (String) -> Unit,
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
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                enabled = enabled,
                placeholder = { Text(stringResource(R.string.reader_search_placeholder)) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { onQueryChange("") }, enabled = enabled, colors = iconColors) {
                            Icon(Icons.Filled.Close, stringResource(R.string.reader_settings_clear))
                        }
                    }
                } else null,
                singleLine = true,
                shape = AppShapes.large,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = themeColors.text,
                    unfocusedTextColor = themeColors.text,
                    disabledTextColor = themeColors.text,
                    focusedBorderColor = themeColors.secondary,
                    unfocusedBorderColor = themeColors.divider,
                    disabledBorderColor = themeColors.divider,
                    focusedPlaceholderColor = themeColors.secondary,
                    unfocusedPlaceholderColor = themeColors.secondary,
                    disabledPlaceholderColor = themeColors.secondary,
                    cursorColor = themeColors.text,
                    selectionColors = TextSelectionColors(themeColors.text, themeColors.text.copy(alpha = 0.24f)),
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = when {
                        query.isBlank() -> stringResource(R.string.reader_search_prompt)
                        matchCount == 0 -> stringResource(R.string.reader_search_empty)
                        searchIndex >= 0 -> stringResource(R.string.reader_search_position, searchIndex + 1, matchCount)
                        else -> stringResource(R.string.reader_search_total, matchCount)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = themeColors.secondary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onPrev, enabled = enabled && searchIndex > 0, colors = iconColors) {
                    Icon(Icons.Filled.ArrowUpward, stringResource(R.string.reader_search_previous_match))
                }
                IconButton(
                    onClick = onNext,
                    enabled = enabled && searchIndex in 0 until matchCount - 1,
                    colors = iconColors,
                ) {
                    Icon(Icons.Filled.ArrowDownward, stringResource(R.string.reader_search_next_match))
                }
            }
        }
    }
}
