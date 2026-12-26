package com.pixiv.reader.core.common.media

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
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

    suspend fun <T> image(
        url: String?,
        version: () -> Any?,
        cached: (() -> T?)? = null,
        read: suspend (ImageCache, check: () -> Unit) -> T,
    ): T {
        // 本地 URI 仍由平台缓存。网络请求先判定原始地址，再交给可能改写镜像的客户端。
        val policy = url?.let(::imageCache) ?: ImageCache.STATIC
        return load(version, cached.takeUnless { policy == ImageCache.NONE }) { read(policy, it) }
    }

    suspend fun <T> load(
        version: () -> Any?,
        cached: (() -> T?)? = null,
        read: suspend (check: () -> Unit) -> T,
    ): T {
        val owner = version() ?: throw CancellationException("Image session closed")
        fun check(request: Job) {
            request.ensureActive()
            if (owner != version()) throw CancellationException("Image session changed")
        }
        // 同步命中没有在途写入。与清理互斥并核对会话即可，不必再登记可取消的子任务。
        if (cached != null) admission.withLock {
            val caller = currentCoroutineContext().job
            check(caller)
            cached()?.let { hit ->
                check(caller)
                return hit
            }
        }
        return coroutineScope {
            val request = coroutineContext.job
            admission.withLock { registry.withLock { active.add(request) } }
            try {
                check(request)
                read { check(request) }.also { check(request) }
            } finally {
                withContext(NonCancellable) { registry.withLock { active.remove(request) } }
            }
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
