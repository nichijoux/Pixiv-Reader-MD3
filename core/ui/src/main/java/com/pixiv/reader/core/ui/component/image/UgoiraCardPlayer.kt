package com.pixiv.reader.core.ui.component.image

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** 卡片内动图加载与播放；[maxDecodeSize] 应传封面宽（px）避免按原图解码浪费内存，离开视口自动取消下载。 */
@Composable
fun UgoiraCardPlayer(
    loader: UgoiraLoader,
    illustId: Long,
    maxDecodeSize: Int,
    modifier: Modifier = Modifier,
) {
    // 按 illustId 绑定进度与帧缓存，避免列表项复用同一槽位时残留旧作品动图
    val progress = remember(illustId) { MutableStateFlow<Float?>(null) }
    val progressValue by progress.collectAsState()
    UgoiraPlayback(
        key = illustId to loader,
        modifier = modifier,
        maxDecodeSize = maxDecodeSize,
        contentScale = ContentScale.Crop,
        loading = { progressValue?.let { UgoiraProgress(it, Modifier.fillMaxSize(), compact = true) } },
    ) {
        // 快速滑过时不拉取压缩包。
        delay(UGOIRA_CARD_LOAD_DEBOUNCE_MS)
        progress.value = 0f
        try {
            loader.prepare(illustId) { progress.value = it }
        } finally {
            progress.value = null
        }
    }
}

private const val UGOIRA_CARD_LOAD_DEBOUNCE_MS = 250L
