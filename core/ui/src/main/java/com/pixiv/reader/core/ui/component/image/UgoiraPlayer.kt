package com.pixiv.reader.core.ui.component.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pixiv.reader.core.common.media.ANIMATION_FRAME_PIXELS
import com.pixiv.reader.core.common.media.FramePlayback
import com.pixiv.reader.core.network.ugoira.UgoiraFrame
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ugoira 双缓冲逐帧播放（后台预解码下一帧，内存峰值 2 帧 Bitmap）；
 * 仅在前台 `STARTED` 生命周期内推进帧循环，[maxDecodeSize] 为 null 时原尺寸解码。
 */
@Composable
fun UgoiraPlayer(
    frames: List<UgoiraFrame>,
    modifier: Modifier = Modifier,
    maxDecodeSize: Int? = null,
    contentScale: ContentScale = ContentScale.Fit,
    loadingContent: (@Composable () -> Unit)? = null,
) {
    var bitmap by remember(frames) { mutableStateOf<Bitmap?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(frames, lifecycleOwner, maxDecodeSize) {
        val playback = FramePlayback(frames.size, { frames[it].delayMs })
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            playback.play(true, { index ->
                withContext(Dispatchers.IO) { decodeSampled(frames[index].file, maxDecodeSize) }
            }) { bitmap = it }
        }
    }

    UgoiraFrameContent(
        bitmap = bitmap?.asImageBitmap(),
        modifier = modifier,
        contentScale = contentScale,
        loadingContent = loadingContent,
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
