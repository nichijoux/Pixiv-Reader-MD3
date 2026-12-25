package com.pixiv.reader.core.common.media

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class ImageCache { NONE, STATIC, PREVIEW }

private val staticImage = Regex("""https://(?:[a-zA-Z0-9-]+\.)+pximg\.net/[a-zA-Z0-9_/-]+\.(?:jpe?g|png|webp|gif)""")
private val preview = Regex("""https://i\.pximg\.net/(?:c/[a-zA-Z0-9_x-]+/)?(?:img-master|novel-cover-master|user-profile|custom-thumb)/[a-zA-Z0-9_/-]+\.(?:jpe?g|png|webp)""")

// 以镜像改写前的地址判断。带签名、站点会话或非规范路径的响应只供当前请求显示。
fun imageCache(url: String): ImageCache = when {
    url.length > 2048 || !url.startsWith("https://") || url.indexOf("//", 8) >= 0 -> ImageCache.NONE
    preview.matches(url) -> ImageCache.PREVIEW
    staticImage.matches(url) -> ImageCache.STATIC
    else -> ImageCache.NONE
}

class ImageRequests {
    private val admission = Mutex()
    private val registry = Mutex()
    private val active = mutableSetOf<Job>()

    suspend fun <T> load(version: () -> Any?, read: suspend (check: () -> Unit) -> T): T = coroutineScope {
        val owner = version() ?: throw CancellationException("Image session closed")
        val request = coroutineContext.job
        fun check() {
            request.ensureActive()
            if (owner != version()) throw CancellationException("Image session changed")
        }
        admission.withLock { registry.withLock { active.add(request) } }
        try {
            check()
            read(::check).also { check() }
        } finally {
            withContext(NonCancellable) { registry.withLock { active.remove(request) } }
        }
    }

    // 先停止旧请求并等写入退出，再清缓存。清理期间的新请求在入口等待，退出只需登记锁。
    suspend fun clear(reset: suspend () -> Unit) = admission.withLock {
        withContext(NonCancellable) {
            val pending = registry.withLock { active.toList() }
            pending.forEach { it.cancel() }
            pending.joinAll()
            reset()
        }
    }
}
