package com.pixiv.reader.shared.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import org.jetbrains.compose.resources.StringResource

val LocalPreviewLanguage = compositionLocalOf<String?> { null }
val LocalSystemLanguage = compositionLocalOf { "" }

/** 同一份资源键，遵循宿主当前语言和局部预览语言。 */
@Composable
expect fun localizedString(resource: StringResource, vararg arguments: Any): String
