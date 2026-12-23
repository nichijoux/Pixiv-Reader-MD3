package com.pixiv.reader.feature.discover.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.pixiv.reader.core.ui.theme.AppShapes
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    onOpenFilter: () -> Unit,
    onOpenReverseSearch: (() -> Unit)? = null,
    showFilter: Boolean = true,
    activeFilterCount: Int = 0,
    fieldModifier: Modifier = Modifier,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heroReturnChrome()
            .background(MaterialTheme.colorScheme.surface)
            .padding(
                start = Spacing.lg,
                end = if (showFilter) Spacing.xs else Spacing.lg,
                top = Spacing.sm,
                bottom = Spacing.sm,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        PixivTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .weight(1f)
                .then(fieldModifier),
            placeholder = stringResource(Res.string.search_placeholder),
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
            trailingIcon = when {
                query.isNotBlank() -> {
                    {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onClear, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = stringResource(Res.string.search_clear),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            TextButton(onClick = onSearch) {
                                Text(
                                    text = stringResource(Res.string.search_action),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
                onOpenReverseSearch != null -> {
                    {
                        IconButton(onClick = onOpenReverseSearch, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Filled.ImageSearch,
                                contentDescription = stringResource(Res.string.discover_entry_reverse_search),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                else -> null
            },
            shape = AppShapes.pill,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Search,
            ),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
        if (showFilter) {
            IconButton(
                onClick = onOpenFilter,
                modifier = Modifier
                    .clip(AppShapes.circle)
                    .size(48.dp),
            ) {
                BadgedBox(
                    badge = {
                        if (activeFilterCount > 0) {
                            Badge { Text("$activeFilterCount") }
                        }
                    },
                ) {
                    Icon(
                        Icons.Filled.FilterList,
                        contentDescription = stringResource(Res.string.search_filter),
                        tint = if (activeFilterCount > 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                    )
                }
            }
        }
    }
}
