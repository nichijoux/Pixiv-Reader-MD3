package com.pixiv.reader.core.download

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// 只按实例识别持有者，同一批次内的不同任务也不能互相释放。
internal class ClaimToken

sealed interface ClaimOutcome<out T> {
    data object Busy : ClaimOutcome<Nothing>
    data class Acquired<T>(val value: T) : ClaimOutcome<T>
}

/**
 * 进程内下载产物认领表：统一覆盖入队检查、Worker 执行与删除操作，
 * 确保同一产物（含动图共享帧目录）任意时刻仅被一个执行者写入或删除。
 */
@Singleton
class DownloadClaimRegistry @Inject constructor() {

    private val mutex = Mutex()
    private val claims = DownloadClaims<String, ClaimToken>()

    internal suspend fun tryClaim(artifactKey: String, token: ClaimToken): Boolean =
        mutex.withLock { claims.claim(artifactKey, token) }

    internal suspend fun release(artifactKey: String, token: ClaimToken) =
        mutex.withLock { claims.release(artifactKey, token) }

    /**
     * 获取成功后零挂起直接进入 `try/finally`，避免在重试循环或取消边界发生令牌泄漏；
     * 释放操作包在 [NonCancellable] 内确保协程取消时必然归还锁。
     */
    suspend fun <T> withClaim(
        artifactKey: String,
        retryCount: Int = 0,
        retryDelayMs: Long = 0L,
        waitForRelease: Boolean = false,
        block: suspend () -> T,
    ): ClaimOutcome<T> {
        val token = ClaimToken()
        var acquired = tryClaim(artifactKey, token)
        var remaining = retryCount
        while (!acquired && waitForRelease) {
            mutex.withLock { claims.released(artifactKey) }?.await()
            acquired = tryClaim(artifactKey, token)
        }
        while (!acquired && remaining > 0) {
            delay(retryDelayMs)
            remaining--
            acquired = tryClaim(artifactKey, token)
        }
        if (!acquired) return ClaimOutcome.Busy
        return try {
            ClaimOutcome.Acquired(block())
        } finally {
            withContext(NonCancellable) {
                release(artifactKey, token)
            }
        }
    }

    suspend fun <T> withClaims(
        artifactKeys: List<String>,
        block: suspend () -> T,
    ): ClaimOutcome<T> {
        val token = ClaimToken()
        if (!mutex.withLock { claims.claimAll(artifactKeys, token) }) return ClaimOutcome.Busy
        return try {
            ClaimOutcome.Acquired(block())
        } finally {
            withContext(NonCancellable) {
                mutex.withLock { artifactKeys.forEach { claims.release(it, token) } }
            }
        }
    }
}
