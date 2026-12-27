package com.pixiv.reader.core.common.download

import com.pixiv.reader.core.common.runNotified
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal expect fun Throwable.isWallpaperFailure(): Boolean

/** 点击时固定作品快照、格式和页码。队列由登录会话持有，旧会话不向新页面发送回执。 */
class ImageActions<T>(
    private val scope: CoroutineScope,
    private val current: () -> Boolean,
    private val submit: suspend (T, DownloadTarget, Int) -> Boolean,
    private val queued: suspend (added: Boolean, animated: Boolean) -> Unit,
    private val failed: suspend (Throwable) -> Unit,
) {
    fun download(source: T, id: Long, count: Int, page: Int? = null, format: UgoiraExportFormat? = null) {
        if (id <= 0L || !current()) return
        scope.launch {
            runNotified(current, failed) {
                val target = imageTarget(id, format?.format, page, count)
                val added = submit(source, target, count)
                ensureActive()
                if (current()) queued(added, target.type == "ugoira")
            }
        }
    }

    fun wallpaper(
        url: String,
        connected: () -> Boolean = current,
        starting: suspend () -> Unit = {},
        apply: suspend (String, suspend () -> Boolean) -> Boolean,
        success: suspend () -> Unit,
        failure: suspend (Throwable) -> Unit,
    ) {
        if (url.isBlank() || !connected()) return
        scope.launch {
            if (!connected()) return@launch
            starting()
            try {
                val applied = apply(url) {
                    ensureActive()
                    connected()
                }
                ensureActive()
                if (connected()) {
                    check(applied) { "Wallpaper unavailable" }
                    success()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                if (!error.isWallpaperFailure()) throw error
                ensureActive()
                if (connected()) failure(error)
            }
        }
    }
}
