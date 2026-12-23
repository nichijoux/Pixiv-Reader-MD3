package com.pixiv.reader.core.ui.component.detail

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pixiv.reader.core.ui.R

@Composable
fun ReverseSearchItems(
    sauceNao: String,
    ascii2d: String,
    onDismiss: () -> Unit,
    enabled: Boolean,
    onOpen: (String) -> Unit,
) {
    val items = listOf(
        R.string.menu_search_saucenao to sauceNao,
        R.string.menu_search_ascii2d to ascii2d,
    )
    items.forEach { (labelRes, targetUrl) ->
        DropdownMenuItem(
            enabled = enabled,
            text = { Text(stringResource(labelRes)) },
            leadingIcon = { Icon(Icons.Filled.ImageSearch, contentDescription = null) },
            onClick = {
                onDismiss()
                onOpen(targetUrl)
            },
        )
    }
}
