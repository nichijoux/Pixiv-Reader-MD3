package com.pixiv.reader.app

import android.net.Uri
import coil.intercept.Interceptor
import coil.request.CachePolicy
import coil.request.ImageResult
import com.pixiv.reader.core.common.media.ImageCache
import com.pixiv.reader.core.common.media.ImageRequests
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
        return try {
            requests.image(url, { version(url) }) { policy, _ ->
                val effective = if (policy == ImageCache.NONE) request.newBuilder()
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .build()
                else request
                chain.proceed(effective)
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            // 页面仍在显示时，主动清缓存或换连接应给出重试入口，不能让进度永远停在加载中。
            throw IOException("Image request invalidated", e)
        }
    }
}
