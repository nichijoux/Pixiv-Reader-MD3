package com.pixiv.reader.shared.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.jetbrains.compose.resources.StringResource

@Composable
actual fun localizedString(resource: StringResource, vararg arguments: Any): String {
    val id = androidStringId(resource.key)
    return if (arguments.isEmpty()) stringResource(id) else stringResource(id, *arguments)
}
