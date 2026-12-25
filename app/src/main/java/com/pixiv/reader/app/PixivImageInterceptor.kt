package com.pixiv.reader.app

import android.net.Uri
import coil.intercept.Interceptor
import coil.request.CachePolicy
import coil.request.ImageResult
import com.pixiv.reader.core.common.media.ImageCache
import com.pixiv.reader.core.common.media.ImageRequests
import com.pixiv.reader.core.common.media.imageCache
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class PixivImageInterceptor(
    private val requests: ImageRequests,
    private val version: (String?) -> Any,
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val url = when (val data = request.data) {
            is String -> data
            is Uri -> data.toString()
            else -> null
        }?.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }
        val eligible = url == null || imageCache(url) != ImageCache.NONE
        val effective = if (eligible) request else request.newBuilder()
            .memoryCachePolicy(CachePolicy.DISABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            .build()
        return try {
            requests.load({ version(url) }) { chain.proceed(effective) }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            // 页面仍在显示时，主动清缓存或换连接应给出重试入口，不能让进度永远停在加载中。
            throw IOException("Image request invalidated", e)
        }
    }
}
