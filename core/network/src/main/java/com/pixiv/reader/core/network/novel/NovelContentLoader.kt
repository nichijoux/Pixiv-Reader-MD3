package com.pixiv.reader.core.network.novel

import android.content.Context
import android.util.Log
import com.pixiv.reader.core.network.BuildConfig
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class NovelContentLoader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pixivRepository: PixivRepository,
) {

    suspend fun load(novelId: Long, forExport: Boolean = false): Result<LoadedNovel> = runCatching {
        val result = pixivRepository.web.readOnlineNovel(novelId, forExport) { body ->
            val html = body.string()
            // 仅显式开启本标签的详细日志时保留诊断文件，正文和原始网页都不写入 logcat。
            if (BuildConfig.DEBUG && Log.isLoggable(TAG, Log.VERBOSE)) runCatching {
                val dir = File(context.cacheDir, "novel_debug").apply { mkdirs() }
                File(dir, "$novelId.html").writeText(html)
            }.onFailure { Log.w(TAG, "保存诊断网页失败 ${it.javaClass.simpleName}") }
            html
        }
        if (BuildConfig.DEBUG) {
            val document = result.document
            Log.d(TAG, "正文块数=${document.blocks.size} 字符数=${document.textLength}")
        }
        result
    }.onFailure { if (it is CancellationException) throw it }

    private companion object {
        const val TAG = "NovelContentLoader"
    }
}
