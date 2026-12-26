package com.pixiv.reader.core.ui.component.image

import android.graphics.Bitmap
import com.pixiv.reader.shared.design.Frames
import androidx.compose.ui.graphics.ImageBitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pixiv.reader.core.common.media.ANIMATION_FRAME_PIXELS
import com.pixiv.reader.core.network.ugoira.UgoiraFrame
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun UgoiraPlayer(
    frames: List<UgoiraFrame>,
    modifier: Modifier = Modifier,
    maxDecodeSize: Int? = null,
    contentScale: ContentScale = ContentScale.Fit,
    loadingContent: (@Composable () -> Unit)? = null,
) {
    UgoiraPlayback(frames, modifier, maxDecodeSize, contentScale, loadingContent, load = { frames })
}

@Composable
fun UgoiraPlayback(
    key: Any,
    modifier: Modifier,
    maxDecodeSize: Int? = null,
    contentScale: ContentScale = ContentScale.Fit,
    loading: (@Composable () -> Unit)? = null,
    failed: @Composable (retry: () -> Unit) -> Unit = {},
    onFailure: (Exception) -> Unit = {},
    load: suspend () -> List<UgoiraFrame>?,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    AnimationPlayer(
        key = remember(key, maxDecodeSize, lifecycle) { Any() },
        playing = true,
        modifier = modifier,
        contentScale = contentScale,
        whileVisible = { play -> lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { play() } },
        loading = loading,
        failed = failed,
        onFailure = onFailure,
        load = {
            val frames = requireNotNull(load())
            object : Frames {
                override val count = frames.size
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
