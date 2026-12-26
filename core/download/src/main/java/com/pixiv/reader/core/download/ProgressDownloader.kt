package com.pixiv.reader.core.download

import okhttp3.HttpUrl.Companion.toHttpUrl
import com.pixiv.reader.core.network.download.receiveImageBytes
import android.content.Context
import com.pixiv.reader.core.network.download.executeCancellable
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call

// 通过 imageCalls 使用当前镜像与 Referer。账号切换时断点只留给原账号。
@Singleton
class ProgressDownloader internal constructor(
    private val downloadDir: File,
    private val calls: Call.Factory,
    private val connection: () -> Any = { calls },
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        pixivRepository: PixivRepository,
    ) : this(File(context.filesDir, "Downloads"), pixivRepository.imageCalls, { pixivRepository.imageClient })

    suspend fun download(
        url: String,
        name: String,
        maxBytes: Long = Long.MAX_VALUE,
        onProgress: suspend (done: Long, total: Long) -> Unit = { _, _ -> },
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val file = File(downloadDir, name).apply { parentFile?.mkdirs() }
            if (file.name.endsWith(".part")) bindDownloadCheckpoint(file)
            val address = url.toHttpUrl()
            readOnConnection(connection) { active ->
                transferTo(file.toPath(), maxBytes, active, open = { FileOutputStream(file, it) }) { target ->
                    calls.receiveImageBytes(address, target.offset, target.offset > maxBytes, active) { call, range ->
                        call.executeCancellable { response ->
                            range.read(
                                response, chunkSize = 8192, keepPrefix = true, maxBytes = maxBytes, active = active,
                            ) { bytes, count, total, partial ->
                                val written = target.write(bytes, count, total, partial)
                                if (count > 0) onProgress(written, total)
                            }
                        }
                    }
                }
            }
            Result.success(file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 协程取消时 OkHttp 可能抛 IOException("Canceled")，统一转为取消透传
            currentCoroutineContext().ensureActive()
            Result.failure(e)
        }
    }
}
