package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.model.BatchIssue
import com.pixiv.reader.core.common.model.BatchStage
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import kotlin.random.Random

/**
 * 跨请求共享的限流冷却器：按来源域名桶记录冷却窗口，尊重服务端 Retry-After，
 * 无响应头时按 5s → 15s → 45s 加随机抖动退避；短等待结束后复查最新冷却防止被其他任务延长。
 */
@Singleton
class DownloadRateLimiter internal constructor(
    private val nowMs: () -> Long,
    private val jitterFraction: () -> Double,
) {
    @Inject
    constructor() : this(
        nowMs = System::currentTimeMillis,
        jitterFraction = { Random.nextDouble(0.0, 0.25) },
    )

    private val mutex = Mutex()
    private val cooldownUntil = mutableMapOf<RateLimitSource, Long>()

    suspend fun remainingCooldownMs(source: RateLimitSource): Long = mutex.withLock {
        val until = cooldownUntil[source] ?: 0L
        (until - nowMs()).coerceAtLeast(0L)
    }

    /**
     * 若剩余冷却 <= [maxInlineWaitMs]，循环等待并复查是否被延长，全部就绪返回 0；
     * 若超过阈值，不空占线程，直接返回剩余毫秒数供调度器延后执行。
     */
    suspend fun awaitOrDefer(
        source: RateLimitSource,
        maxInlineWaitMs: Long = DEFAULT_MAX_INLINE_WAIT_MS,
    ): Long {
        while (true) {
            val remaining = remainingCooldownMs(source)
            if (remaining <= 0L) return 0L
            if (remaining > maxInlineWaitMs) return remaining
            delay(remaining)
        }
    }

    suspend fun recordRateLimit(
        source: RateLimitSource,
        retryAfterMs: Long?,
        attempt: Int,
    ): Long {
        val delayMs = if (retryAfterMs != null && retryAfterMs > 0L) {
            retryAfterMs.coerceIn(MIN_BACKOFF_MS, MAX_RETRY_AFTER_MS)
        } else {
            val step = BASE_BACKOFF_MS.getOrElse((attempt - 1).coerceAtLeast(0)) { BASE_BACKOFF_MS.last() }
            (step * (1.0 + jitterFraction().coerceIn(0.0, 0.25))).toLong()
                .coerceIn(MIN_BACKOFF_MS, MAX_SYNTHETIC_BACKOFF_MS)
        }
        val targetUntil = nowMs() + delayMs
        mutex.withLock {
            val existing = cooldownUntil[source] ?: 0L
            if (targetUntil > existing) {
                cooldownUntil[source] = targetUntil
            }
        }
        return delayMs
    }

    internal suspend fun retry(
        error: Exception,
        source: RateLimitSource,
        attempt: Int,
        lastScanAttempt: Boolean = false,
    ): BatchRetry {
        if (error is SafExportPermissionException) {
            return BatchRetry(stop = BatchStop(BatchStage.FAILED, BatchIssue.SAF_REVOKED))
        }
        val code = extractHttpCode(error)
        val origin = extractSource(error, source)
        if (isAppAuthFailure(code, origin)) return BatchRetry(stop = BatchStop(BatchStage.PAUSED_AUTH))
        if (isRateLimitCode(code)) {
            val wait = recordRateLimit(origin, extractRetryAfterMs(error), attempt)
            if (wait > DEFAULT_MAX_INLINE_WAIT_MS || lastScanAttempt) {
                return BatchRetry(stop = BatchStop(BatchStage.WAITING_RETRY, BatchIssue.RATE_LIMITED, wait))
            }
            return BatchRetry(delayMs = wait)
        }
        return BatchRetry(delayMs = 2_000L * attempt, permanent = isPermanentClientError(code, origin))
    }

    suspend fun clearAll() = mutex.withLock {
        cooldownUntil.clear()
    }

    companion object {
        const val DEFAULT_MAX_INLINE_WAIT_MS = 30_000L
        private const val MIN_BACKOFF_MS = 1_000L
        private const val MAX_SYNTHETIC_BACKOFF_MS = 15 * 60_000L
        private const val MAX_RETRY_AFTER_MS = 24 * 60 * 60_000L
        private val BASE_BACKOFF_MS = longArrayOf(5_000L, 15_000L, 45_000L)

        fun extractHttpCode(throwable: Throwable): Int? = when (throwable) {
            is HttpDownloadException -> throwable.code
            is HttpException -> throwable.code()
            else -> throwable.cause?.let { if (it !== throwable) extractHttpCode(it) else null }
        }

        fun extractSource(throwable: Throwable, fallback: RateLimitSource): RateLimitSource =
            when (throwable) {
                is HttpDownloadException -> throwable.source
                is HttpException -> {
                    val host = throwable.response()?.raw()?.request?.url?.host.orEmpty()
                    when {
                        host.contains("pximg") -> RateLimitSource.IMAGE_CDN
                        host.contains("www.pixiv.net") -> RateLimitSource.WEB_API
                        host.contains("app-api.pixiv.net") -> RateLimitSource.APP_API
                        else -> fallback
                    }
                }
                else -> throwable.cause?.let { if (it !== throwable) extractSource(it, fallback) else fallback }
                    ?: fallback
            }

        fun extractRetryAfterMs(throwable: Throwable, nowMs: Long = System.currentTimeMillis()): Long? =
            when (throwable) {
                is HttpDownloadException -> throwable.retryAfterMs
                is HttpException -> parseRetryAfterHeaderMs(
                    throwable.response()?.headers()?.get("Retry-After"),
                    nowMs = nowMs,
                )
                else -> throwable.cause?.let { if (it !== throwable) extractRetryAfterMs(it, nowMs) else null }
            }

        fun isRateLimitCode(code: Int?): Boolean = transferFailure(code) == TransferFailure.RATE_LIMIT

        /** 仅 App API 的 401/403 视为鉴权失效；CDN 403 属单作品防盗链/删除错误，不暂停整批。 */
        fun isAppAuthFailure(code: Int?, source: RateLimitSource): Boolean =
            source == RateLimitSource.APP_API && (code == 401 || code == 403)

        fun isPermanentClientError(code: Int?, source: RateLimitSource): Boolean =
            transferFailure(code, image = source == RateLimitSource.IMAGE_CDN) == TransferFailure.PERMANENT
    }
}
