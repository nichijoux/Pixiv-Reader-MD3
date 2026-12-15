package com.pixiv.reader.core.download

import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 每次执行持有的唯一认领令牌：即使是同类型独立任务（如同一动图的 ZIP/MP4）也不会互相误放行。 */
data class ClaimToken(
    val id: Long,
    val batchId: Long? = null,
)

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
    private val seq = AtomicLong(0L)
    private val activeClaims = mutableMapOf<String, ClaimToken>()
    private val releases = mutableMapOf<String, CompletableDeferred<Unit>>()

    fun newToken(batchId: Long? = null): ClaimToken = ClaimToken(
        id = seq.incrementAndGet(),
        batchId = batchId,
    )

    suspend fun tryClaim(artifactKey: String, token: ClaimToken): Boolean = mutex.withLock {
        if (activeClaims.containsKey(artifactKey)) return@withLock false
        activeClaims[artifactKey] = token
        true
    }

    /** 原子认领多个键（如动图产物键 + 帧目录锁），任一失败立即全部回滚。 */
    suspend fun tryClaimAll(artifactKeys: List<String>, token: ClaimToken): Boolean = mutex.withLock {
        if (artifactKeys.any { activeClaims.containsKey(it) }) return@withLock false
        artifactKeys.forEach { activeClaims[it] = token }
        true
    }

    suspend fun release(artifactKey: String, token: ClaimToken) = mutex.withLock {
        if (activeClaims[artifactKey]?.id == token.id) {
            activeClaims.remove(artifactKey)
            releases.remove(artifactKey)?.complete(Unit)
        }
    }

    suspend fun releaseAll(artifactKeys: List<String>, token: ClaimToken) = mutex.withLock {
        artifactKeys.forEach { key ->
            if (activeClaims[key]?.id == token.id) {
                activeClaims.remove(key)
                releases.remove(key)?.complete(Unit)
            }
        }
    }

    suspend fun isClaimed(artifactKey: String): Boolean = mutex.withLock {
        activeClaims.containsKey(artifactKey)
    }

    /**
     * 获取成功后零挂起直接进入 `try/finally`，避免在重试循环或取消边界发生令牌泄漏；
     * 释放操作包在 [NonCancellable] 内确保协程取消时必然归还锁。
     */
    suspend fun <T> withClaim(
        artifactKey: String,
        batchId: Long? = null,
        retryCount: Int = 0,
        retryDelayMs: Long = 0L,
        waitForRelease: Boolean = false,
        block: suspend () -> T,
    ): ClaimOutcome<T> {
        val token = newToken(batchId)
        var acquired = tryClaim(artifactKey, token)
        var remaining = retryCount
        while (!acquired && waitForRelease) {
            val release = mutex.withLock {
                if (artifactKey in activeClaims) releases.getOrPut(artifactKey) { CompletableDeferred() } else null
            }
            release?.await()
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
        batchId: Long? = null,
        block: suspend () -> T,
    ): ClaimOutcome<T> {
        val token = newToken(batchId)
        if (!tryClaimAll(artifactKeys, token)) return ClaimOutcome.Busy
        return try {
            ClaimOutcome.Acquired(block())
        } finally {
            withContext(NonCancellable) {
                releaseAll(artifactKeys, token)
            }
        }
    }
}
