package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.download.ownsDownload
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class OwnerChanged : CancellationException()

private class DownloadSession(val owner: Long, val current: () -> Boolean) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<DownloadSession>
}

suspend fun downloadOwner() = currentCoroutineContext()[DownloadSession]?.owner

// 阻塞写盘结束后，账号观察协程可能尚未运行。发布前同步复核会话代次。
suspend fun ensureDownloadActive() = ensureDownloadActive(currentCoroutineContext())

fun ensureDownloadActive(context: CoroutineContext) {
    context.ensureActive()
    if (context[DownloadSession]?.current?.invoke() == false) throw OwnerChanged()
}

suspend fun <T : Any> whileAccountActive(
    activeUid: StateFlow<Long>?,
    owner: Long,
    current: () -> Boolean = { activeUid != null && ownsDownload(owner, activeUid.value) },
    block: suspend () -> T,
): T? {
    if (!current()) return null
    return try {
        coroutineScope {
            val watcher = activeUid?.let { accounts ->
                launch(start = CoroutineStart.UNDISPATCHED) {
                    accounts.first { it != owner }
                    this@coroutineScope.cancel(OwnerChanged())
                }
            }
            try {
                ensureActive()
                withContext(DownloadSession(owner, current)) {
                    ensureDownloadActive()
                    block().also { ensureDownloadActive() }
                }
            } finally {
                watcher?.cancel()
            }
        }
    } catch (_: OwnerChanged) {
        currentCoroutineContext().ensureActive()
        null
    }
}
