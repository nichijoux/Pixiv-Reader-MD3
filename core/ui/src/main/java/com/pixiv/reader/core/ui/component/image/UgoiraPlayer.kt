package com.pixiv.reader.core.ui.component.image

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.fillMaxSize
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import android.graphics.Bitmap
import com.pixiv.reader.shared.design.Frames
import androidx.compose.ui.graphics.ImageBitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import com.pixiv.reader.core.common.media.FrameBudget
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pixiv.reader.core.common.media.ANIMATION_FRAME_PIXELS
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// 同屏卡片共用预算，给当前帧、预读和详情页留出空间。
private val cardBudget = FrameBudget(minOf(Runtime.getRuntime().maxMemory() / 32, 8L shl 20))
private val detailBudget = FrameBudget(minOf(Runtime.getRuntime().maxMemory() / 8, 32L shl 20))

@Composable
fun UgoiraPlayback(
    loader: UgoiraLoader,
    illustId: Long,
    modifier: Modifier,
    maxDecodeSize: Int? = null,
    card: Boolean = false,
    loading: @Composable (Float?) -> Unit = { it?.let { value -> UgoiraProgress(value, Modifier.fillMaxSize(), card) } },
    failed: @Composable (retry: () -> Unit) -> Unit = {},
    onFailure: (Exception) -> Unit = {},
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val key = remember(loader, illustId, maxDecodeSize, lifecycle) { Any() }
    val progress = remember(key) { MutableStateFlow<Float?>(null) }
    AnimationPlayer(
        key = key,
        playing = true,
        modifier = modifier,
        contentScale = if (card) ContentScale.Crop else ContentScale.Fit,
        whileVisible = { play -> lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { play() } },
        loading = {
            val value by progress.collectAsState()
            loading(value)
        },
        failed = failed,
        onFailure = onFailure,
        load = {
            // 快速滑过卡片时不请求压缩包。加载由播放器持有，切换作品后旧帧不能更新新页。
            if (card) delay(250L)
            progress.value = 0f
            val frames = requireNotNull(loader.prepare(illustId) { progress.value = it })
            object : Frames {
                override val count = frames.size
                override val budget = if (card) cardBudget else detailBudget
                override fun byteSize(image: ImageBitmap) = image.asAndroidBitmap().allocationByteCount.toLong()
                override fun duration(index: Int) = frames[index].delayMs
                override suspend fun frame(index: Int): ImageBitmap = withContext(Dispatchers.IO) {
                    requireNotNull(decodeSampled(frames[index].file, maxDecodeSize)).asImageBitmap()
                }
            }
        },
    )
}

private fun decodeSampled(file: File, maxSize: Int?): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxSize != null && maxSize > 0 &&
        (bounds.outWidth / sample / 2 >= maxSize || bounds.outHeight / sample / 2 >= maxSize)
    ) {
        sample *= 2
    }
    if ((bounds.outWidth / sample).toLong() * (bounds.outHeight / sample) > ANIMATION_FRAME_PIXELS) return null
    return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
}
