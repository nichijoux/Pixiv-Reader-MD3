package com.pixiv.reader.core.download

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred

// 由调度器已有的互斥锁保护。只认领整组空闲键，迟到的 finally 不能释放同键的新执行者。
class DownloadClaims<K, T : Any>(private val mutex: Mutex) {
    private val holders = mutableMapOf<K, T>()
    private val releases = mutableMapOf<K, CompletableDeferred<Unit>>()

    operator fun get(key: K) = holders[key]
    operator fun contains(key: K) = key in holders
    fun isEmpty() = holders.isEmpty()

    fun claim(key: K, token: T): Boolean {
        if (key in holders) return false
        holders[key] = token
        return true
    }

    fun claimAll(keys: List<K>, token: T): Boolean {
        if (keys.any { it in holders }) return false
        keys.forEach { holders[it] = token }
        return true
    }

    // 与认领之间不能挂起。无论执行是否取消，都只归还本次认领的令牌。
    suspend fun <R> whileClaimed(keys: List<K>, token: T, block: suspend () -> R): R {
        try {
            return block()
        } finally {
            withContext(NonCancellable) {
                mutex.withLock { keys.forEach { release(it, token) } }
            }
        }
    }

    fun released(key: K): Deferred<Unit>? =
        if (key in holders) releases.getOrPut(key) { CompletableDeferred() } else null

    fun release(key: K, token: T) {
        if (holders[key] !== token) return
        holders.remove(key)
        releases.remove(key)?.complete(Unit)
    }
}
