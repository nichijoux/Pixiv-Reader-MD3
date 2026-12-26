package com.pixiv.reader.core.ui.component.detail

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun ReverseSearchItems(
    imageUrl: String?,
    links: (String) -> Pair<String, String>,
    onDismiss: () -> Unit,
    enabled: Boolean,
    onOpen: (String) -> Unit,
) {
    if (imageUrl.isNullOrBlank()) return
    val (sauceNao, ascii2d) = remember(imageUrl) { links(imageUrl) }
    val items = listOf(
        Res.string.menu_search_saucenao to sauceNao,
        Res.string.menu_search_ascii2d to ascii2d,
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
