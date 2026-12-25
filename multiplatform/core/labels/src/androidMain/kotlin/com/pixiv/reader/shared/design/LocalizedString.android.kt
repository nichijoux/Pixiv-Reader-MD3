package com.pixiv.reader.shared.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.jetbrains.compose.resources.StringResource

fun StringResource.androidResourceId(): Int = androidStringId(key)

@Composable
actual fun localizedString(resource: StringResource, vararg arguments: Any): String {
    val id = resource.androidResourceId()
    return if (arguments.isEmpty()) stringResource(id) else stringResource(id, *arguments)
}
