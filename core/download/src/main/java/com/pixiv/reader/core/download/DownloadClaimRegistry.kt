package com.pixiv.reader.core.download

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    private val claims = DownloadClaims<String, ClaimToken>(mutex)

    internal suspend fun tryClaim(artifactKey: String, token: ClaimToken): Boolean =
        mutex.withLock { claims.claim(artifactKey, token) }

    internal suspend fun release(artifactKey: String, token: ClaimToken) =
        mutex.withLock { claims.release(artifactKey, token) }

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
        return claims.whileClaimed(listOf(artifactKey), token) { ClaimOutcome.Acquired(block()) }
    }

    internal suspend fun exclusive(key: String, wait: Boolean, block: suspend () -> Boolean): Boolean =
        (withClaim(key, waitForRelease = wait, block = block) as? ClaimOutcome.Acquired)?.value == true

    suspend fun <T> withClaims(
        artifactKeys: List<String>,
        block: suspend () -> T,
    ): ClaimOutcome<T> {
        val token = ClaimToken()
        if (!mutex.withLock { claims.claimAll(artifactKeys, token) }) return ClaimOutcome.Busy
        return claims.whileClaimed(artifactKeys, token) { ClaimOutcome.Acquired(block()) }
    }
}
