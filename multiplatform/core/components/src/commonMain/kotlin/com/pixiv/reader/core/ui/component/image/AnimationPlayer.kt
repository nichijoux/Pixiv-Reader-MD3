package com.pixiv.reader.core.ui.component.image

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.pixiv.reader.core.common.media.FramePlayback
import com.pixiv.reader.core.network.ugoira.UgoiraState
import com.pixiv.reader.shared.design.Frames
import com.pixiv.reader.shared.design.localizedString
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive

@Composable
fun AnimationPlayer(
    key: Any,
    playing: Boolean,
    modifier: Modifier,
    load: suspend () -> Frames,
    contentDescription: String? = localizedString(Res.string.ugoira_cd),
    contentScale: ContentScale = ContentScale.Fit,
    whileVisible: suspend (suspend () -> Unit) -> Unit = { it() },
    loading: (@Composable () -> Unit)? = null,
    failed: @Composable (retry: () -> Unit) -> Unit = {},
    onFailure: (Exception) -> Unit = {},
) {
    var attempt by remember(key) { mutableIntStateOf(0) }
    var state by remember(key, attempt) { mutableStateOf<UgoiraState<ImageBitmap>>(UgoiraState.Loading()) }
    val running by rememberUpdatedState(playing)
    val notify by rememberUpdatedState(onFailure)
    LaunchedEffect(key, attempt) {
        try {
            val sequence = load()
            try {
                ensureActive()
                require(sequence.count > 0)
                val playback = FramePlayback(sequence.count, sequence::duration)
                // 暂停仅取消当前帧的预读；释放帧源前等待解码退出。
                whileVisible {
                    snapshotFlow { running }.collectLatest { active ->
                        playback.play(active, sequence::frame) { state = UgoiraState.Ready(it) }
                    }
                }
            } finally {
                sequence.close()
            }
        } catch (e: Exception) {
            if (isActive) {
                state = UgoiraState.Failed
                notify(e)
            }
            if (e is CancellationException) throw e
        }
    }
    if (state is UgoiraState.Failed) failed { attempt++ }
    else UgoiraFrameContent((state as? UgoiraState.Ready)?.value, modifier, contentScale, contentDescription, loading)
}
