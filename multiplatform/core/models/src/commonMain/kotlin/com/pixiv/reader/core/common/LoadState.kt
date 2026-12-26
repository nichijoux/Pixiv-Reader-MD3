package com.pixiv.reader.core.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

enum class MessageType { INFO, SUCCESS, ERROR }

interface ResourceNotice<out R : Any> {
    val text: R
    val type: MessageType
    val args: List<Any>
    val actionRes: R?
    val onAction: (() -> Unit)?
}

// 消息可能排队至下一帧。提交前和失败回调前均核对页面或账号是否仍有效。
suspend fun runNotified(
    current: () -> Boolean = { true },
    onFailure: suspend (Throwable) -> Unit,
    action: suspend () -> Unit,
) {
    if (!current()) return
    try {
        action()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (current()) onFailure(e)
    }
}

// 点击时就抢占提交权。切换目标后，旧请求的回执不能释放新目标的忙碌状态。
fun <S> MutableStateFlow<S>.launchChange(
    scope: CoroutineScope,
    from: S,
    pending: S,
    success: S,
    current: () -> Boolean,
    finish: suspend (Result<Unit>) -> Unit,
    change: suspend () -> Unit,
) {
    if (!scope.isActive || !current() || !compareAndSet(from, pending)) return
    scope.launch {
        val result = try {
            if (!current()) return@launch
            Result.success(change())
        } catch (e: CancellationException) {
            if (current()) compareAndSet(pending, from)
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        if (current() && compareAndSet(pending, if (result.isSuccess) success else from)) finish(result)
    }
}

enum class FailureKind(val retryable: Boolean = false) {
    OFFLINE(true), CONNECTION(true), TIMEOUT(true), RATE_LIMIT(true), SERVER(true),
    AUTH, FORBIDDEN, NOT_FOUND, OTHER,
}

private val responseCode = Regex("""\bhttp(?:/\d(?:\.\d)?)?\s+(\d{3})\b""")

fun failureKind(message: String?, online: Boolean = true): FailureKind {
    if (!online) return FailureKind.OFFLINE
    val text = message?.lowercase() ?: return FailureKind.OTHER
    val code = responseCode.find(text)?.groupValues?.get(1)?.toIntOrNull()
    return when {
        code == 401 || "invalid_grant" in text -> FailureKind.AUTH
        code == 403 -> FailureKind.FORBIDDEN
        code == 404 -> FailureKind.NOT_FOUND
        code == 429 || "rate limit" in text -> FailureKind.RATE_LIMIT
        code == 408 || "timeout" in text || "timed out" in text -> FailureKind.TIMEOUT
        code != null && code in 500..599 -> FailureKind.SERVER
        "unable to resolve host" in text || "failed to connect" in text ||
            "network is unreachable" in text || "connection reset" in text -> FailureKind.CONNECTION
        else -> FailureKind.OTHER
    }
}

// 取消有时被包装在 Result 或 I/O 异常里，不能按普通失败展示或触发重试。
fun Throwable.cancellationCause(): CancellationException? =
    generateSequence(this) { it.cause }.take(16).filterIsInstance<CancellationException>().firstOrNull()

fun Throwable.feedbackFailure(): FailureKind? {
    if (cancellationCause() != null) return null
    return generateSequence(this) { it.cause }.take(16)
        .map { failureKind(it.message) }.firstOrNull { it != FailureKind.OTHER } ?: FailureKind.OTHER
}

sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>

    data class Content<T>(val data: T) : LoadState<T>

    data class Error(val message: String? = null) : LoadState<Nothing>
}

inline fun <T, R> LoadState<T>.mapContent(transform: (T) -> R): LoadState<R> = when (this) {
    is LoadState.Content -> LoadState.Content(transform(data))
    is LoadState.Error -> this
    LoadState.Loading -> LoadState.Loading
}
