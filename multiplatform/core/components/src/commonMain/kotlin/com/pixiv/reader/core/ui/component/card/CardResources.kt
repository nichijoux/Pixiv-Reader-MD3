package com.pixiv.reader.core.ui.component.card

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

typealias CardImage = @Composable (url: String?, description: String?, modifier: Modifier) -> Unit

// 按需读取当前语言的文案，避免在瀑布流的每个卡片上提前格式化下载、屏蔽和系列信息。
class CardResources(
    val image: CardImage,
    val menu: @Composable () -> String,
    val editBookmark: @Composable () -> String,
    val bookmark: @Composable (checked: Boolean) -> String,
    val blocked: @Composable () -> String,
    val revealHint: @Composable () -> String,
    val downloadProgress: @Composable (percent: Int) -> String,
    val downloadFailed: @Composable () -> String,
    val seriesParts: @Composable (count: Int) -> String,
    val seriesCharacters: @Composable (formatted: String) -> String,
    val seriesStatus: @Composable (concluded: Boolean) -> String,
)
