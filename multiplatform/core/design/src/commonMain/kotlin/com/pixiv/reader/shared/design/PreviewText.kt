package com.pixiv.reader.shared.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

val LocalSystemLanguage = compositionLocalOf { "" }
val LocalPreviewLanguage = compositionLocalOf<String?> { null }

private val numberedArgument = Regex("""%(\d+)\$[ds]""")

/** 只有外观向导覆盖语言，普通界面继续按平台读取资源。 */
@Composable
fun previewText(resource: StringResource, vararg arguments: Any): String {
    val language = LocalPreviewLanguage.current
    if (!language.isNullOrEmpty()) {
        val index = when {
            language.startsWith("en") -> 1
            language.startsWith("zh-TW") || language.startsWith("zh-Hant") ||
                language.startsWith("zh-HK") || language.startsWith("zh-MO") -> 2
            language.startsWith("ja") -> 3
            else -> 0
        }
        val value = previewLabels[resource]?.get(index)
        if (value != null) {
            return numberedArgument.replace(value) { match ->
                arguments[match.groupValues[1].toInt() - 1].toString()
            }
        }
    }
    return if (arguments.isEmpty()) stringResource(resource) else stringResource(resource, *arguments)
}
