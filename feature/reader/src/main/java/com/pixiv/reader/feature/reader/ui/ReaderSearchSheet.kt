package com.pixiv.reader.feature.reader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.list.isolateVerticalNestedScroll
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.reader.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderSearchSheet(
    query: String,
    onQueryChange: (String) -> Unit,
    searchResults: List<Int>,
    searchIndex: Int,
    fullText: String?,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = Spacing.lgPlus)
                .padding(bottom = 28.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                placeholder = { Text(stringResource(R.string.reader_search_placeholder)) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.reader_settings_clear),
                            )
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        if (searchResults.isNotEmpty()) onNext()
                    },
                ),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val statusText = when {
                    query.isBlank() -> stringResource(R.string.reader_search_prompt)
                    searchResults.isEmpty() -> stringResource(R.string.reader_search_empty)
                    searchIndex >= 0 -> stringResource(
                        R.string.reader_search_position,
                        searchIndex + 1,
                        searchResults.size,
                    )
                    else -> stringResource(R.string.reader_search_total, searchResults.size)
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onPrev, enabled = searchIndex > 0) {
                    Icon(
                        Icons.Filled.ArrowUpward,
                        contentDescription = stringResource(R.string.reader_cd_prev),
                    )
                }
                IconButton(onClick = onNext, enabled = searchIndex in 0 until searchResults.size - 1) {
                    Icon(
                        Icons.Filled.ArrowDownward,
                        contentDescription = stringResource(R.string.reader_cd_next),
                    )
                }
            }
            if (searchResults.isNotEmpty()) {
                val listState = rememberLazyListState()
                val highlightBg = MaterialTheme.colorScheme.primaryContainer
                val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .isolateVerticalNestedScroll(listState),
                    contentPadding = PaddingValues(top = Spacing.sm, bottom = Spacing.sm),
                ) {
                    items(searchResults.take(100), key = { it }) { offset ->
                        val snippet = remember(fullText, offset, query, highlightBg, highlightFg) {
                            highlightedSnippet(
                                fullText = fullText,
                                offset = offset,
                                query = query,
                                highlightStyle = SpanStyle(
                                    background = highlightBg,
                                    color = highlightFg,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                        }
                        Text(
                            text = snippet,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(offset) }
                                .padding(vertical = Spacing.sm),
                        )
                    }
                }
            }
        }
    }
}

private fun highlightedSnippet(
    fullText: String?,
    offset: Int,
    query: String,
    highlightStyle: SpanStyle,
): AnnotatedString {
    val text = fullText ?: return AnnotatedString("")
    val start = (offset - 12).coerceAtLeast(0)
    val end = (offset + query.length + 32).coerceAtMost(text.length)
    val prefix = if (start > 0) "…" else ""
    val body = text.substring(start, end).replace('\n', ' ')
    val matchStart = prefix.length + (offset - start).coerceAtLeast(0)
    val matchEnd = (matchStart + query.length).coerceAtMost(prefix.length + body.length)
    return buildAnnotatedString {
        append(prefix)
        append(body)
        if (query.isNotEmpty() && matchStart < matchEnd) {
            addStyle(highlightStyle, matchStart, matchEnd)
        }
    }
}
