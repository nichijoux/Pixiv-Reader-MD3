package com.pixiv.reader.core.network.update

import android.content.Context
import android.os.Build
import com.pixiv.reader.core.network.download.executeCancellable
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState

    data class Downloading(
        val tagName: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateDownloadState {
        val progress: Float?
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else null
    }

    data class ReadyToInstall(
        val tagName: String,
        val apkFile: File,
    ) : UpdateDownloadState

    data class Failed(
        val tagName: String,
        val message: String,
    ) : UpdateDownloadState
}

/**
 * 应用内更新 APK 下载器（进程级单例，供启动弹窗与「我的」页共用进度状态）：
 * 按设备 ABI 选取对应 APK 写入 `cacheDir/updates/`，先落 `.part` 校验完整再原子重命名，
 * 避免半截包被系统安装器解析失败。
 */
@Singleton
class AppUpdateDownloader @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _state = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val state: StateFlow<UpdateDownloadState> = _state.asStateFlow()

    private var generation = 0L
    private var downloadJob: Job? = null

    /** 若无匹配当前 ABI 的 APK 返回 false，调用方可退回浏览器打开 Release 页。 */
    @Synchronized
    fun startDownload(
        release: AppRelease,
        supportedAbis: List<String> = Build.SUPPORTED_ABIS.toList(),
    ): Boolean {
        val asset = selectApkAsset(release.assets, supportedAbis) ?: return false
        val current = _state.value
        if (current is UpdateDownloadState.Downloading && current.tagName == release.tagName) {
            return true
        }
        val token = ++generation
        fun publish(state: UpdateDownloadState) = synchronized(this) {
            if (token == generation) _state.value = state
        }
        downloadJob?.cancel()
        val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }
        val targetFile = File(updatesDir, sanitizeApkFileName(asset.name, release.tagName))
        // 同版本且字节数一致的已下载 APK 直接复用，免去重复下载
        if (targetFile.isFile && targetFile.length() > 0L &&
            (asset.sizeBytes <= 0L || targetFile.length() == asset.sizeBytes)
        ) {
            _state.value = UpdateDownloadState.ReadyToInstall(release.tagName, targetFile)
            return true
        }

        _state.value = UpdateDownloadState.Downloading(
            tagName = release.tagName,
            downloadedBytes = 0L,
            totalBytes = asset.sizeBytes,
        )
        downloadJob = scope.launch {
            val partFile = File(updatesDir, "${targetFile.name}.$token.part")
            try {
                // 清理旧版残留 APK 与未完成分片，避免缓存目录堆积
                synchronized(this@AppUpdateDownloader) {
                    if (token != generation) return@launch
                    updatesDir.listFiles()?.filter { it != targetFile && it != partFile }?.forEach { it.delete() }
                }
                val request = Request.Builder()
                    .url(asset.downloadUrl)
                    .header("Accept", "application/octet-stream")
                    .header("User-Agent", "PixivReader-Android")
                    .build()
                client.newCall(request).executeCancellable { response ->
                    check(response.isSuccessful) { "HTTP ${response.code}" }
                    val body = response.body
                    val contentLength = body.contentLength().takeIf { it > 0L } ?: asset.sizeBytes
                    var downloaded = 0L
                    var lastEmitTimeMs = 0L
                    body.byteStream().use { input ->
                        partFile.outputStream().use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitTimeMs >= PROGRESS_EMIT_INTERVAL_MS ||
                                    (contentLength > 0L && downloaded >= contentLength)
                                ) {
                                    lastEmitTimeMs = now
                                    publish(UpdateDownloadState.Downloading(
                                        tagName = release.tagName,
                                        downloadedBytes = downloaded,
                                        totalBytes = contentLength,
                                    ))
                                }
                            }
                            output.flush()
                        }
                    }
                    check(downloaded > 0L) { "Empty APK file" }
                    if (contentLength > 0L) {
                        check(downloaded == contentLength) {
                            "Incomplete APK ($downloaded / $contentLength bytes)"
                        }
                    }
                }
                synchronized(this@AppUpdateDownloader) {
                    if (token == generation) {
                        check(partFile.renameTo(targetFile)) { "Failed to finalize APK file" }
                        _state.value = UpdateDownloadState.ReadyToInstall(release.tagName, targetFile)
                    }
                }
            } catch (e: CancellationException) {
                publish(UpdateDownloadState.Idle)
                throw e
            } catch (e: Exception) {
                publish(UpdateDownloadState.Failed(release.tagName, e.message.orEmpty()))
            } finally {
                partFile.delete()
            }
        }
        return true
    }

    @Synchronized
    fun cancel() {
        generation++
        downloadJob?.cancel()
        downloadJob = null
        _state.value = UpdateDownloadState.Idle
    }

    companion object {
        internal const val UPDATES_DIR_NAME = "updates"
        private const val PROGRESS_EMIT_INTERVAL_MS = 80L

        internal fun sanitizeApkFileName(assetName: String, tagName: String): String {
            val cleaned = assetName
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .takeIf { it.isNotBlank() }
                ?: "PixivReader-${tagName.replace(Regex("[^A-Za-z0-9._-]"), "_")}.apk"
            return if (cleaned.endsWith(".apk", ignoreCase = true)) cleaned else "$cleaned.apk"
        }
    }
}
