package com.pixiv.reader.core.download

import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.common.download.DownloadRow
import com.pixiv.reader.core.common.download.DownloadTarget
import com.pixiv.reader.core.common.download.mayEnqueue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// 先冻结点击时仍可见的作品。分页重叠只保留同一作品的第一张卡片。
inline fun <T> selectedWorks(items: List<T>, selected: Set<Long>?, id: (T) -> Long): Map<Long, T> = buildMap {
    for (item in items) {
        val key = id(item)
        if (key > 0L && (selected == null || key in selected) && key !in this) put(key, item)
    }
}

// 启动对账与用户取消都要等原执行者退出，再读一次索引。终态、批次接手和替换任务均优先。
suspend fun <T : Any> settleInterruptedDownload(
    row: (T) -> DownloadRow,
    read: suspend () -> T?,
    exclusive: suspend (suspend () -> Boolean) -> Boolean,
    cancel: (suspend (T) -> Boolean)? = null,
    scheduled: suspend () -> Boolean = { false },
    commit: suspend (T) -> Unit,
): Boolean {
    if (cancel != null) {
        val active = read() ?: return true
        if (!row(active).canCancel || !cancel(active)) return false
    } else if (scheduled()) return false
    return exclusive {
        val latest = read() ?: return@exclusive true
        val state = row(latest)
        if (state.managed) return@exclusive false
        if (state.canCancel) commit(latest)
        true
    }
}

enum class Submission { ENQUEUED, COMPLETE, BUSY }

// 调用方持有对应范围的调度锁。失败回滚时必须再次读取，不能撤销已经接手的下一次任务。
suspend fun <T : Any> submitOnce(
    target: DownloadTarget,
    read: suspend () -> T?,
    row: (T) -> DownloadRow,
    retry: T? = null,
    complete: (T?) -> Boolean,
    scheduled: suspend () -> Boolean,
    pending: (T?) -> T,
    write: suspend (T?) -> Unit,
    schedule: suspend (T) -> Unit,
): Submission {
    if (!target.supported) return Submission.BUSY
    val previous = read()
    val state = previous?.let(row)
    if (retry != null && (previous != retry || state?.canRetry != true)) return Submission.BUSY
    if (complete(previous)) return Submission.COMPLETE
    if (!mayEnqueue(state?.rawState, state?.managed == true, scheduled(), complete = false)) return Submission.BUSY
    val next = pending(previous)
    write(next)
    try {
        schedule(next)
    } catch (failure: Exception) {
        if (read() == next) write(previous)
        throw failure
    }
    return Submission.ENQUEUED
}

// 一次认领只执行一次。宿主负责验证回执、发布文件与原子提交，确认失败保留断点，取消不记失败。
suspend fun <S, T : Any> executeDownload(
    checkOwner: suspend () -> Unit,
    prepare: suspend () -> S,
    recover: suspend (S) -> T? = { null },
    transfer: suspend (S) -> T,
    confirm: suspend (S, T) -> Unit,
    failed: suspend (Exception) -> Unit = {},
): Result<T> {
    suspend fun active() {
        currentCoroutineContext().ensureActive()
        checkOwner()
    }
    return try {
        active()
        val state = prepare()
        active()
        val published = recover(state) ?: run {
            active()
            transfer(state)
        }
        active()
        confirm(state, published)
        Result.success(published)
    } catch (e: CancellationException) {
        throw e
    } catch (failure: Exception) {
        active()
        failed(failure)
        Result.failure(failure)
    }
}

// ZIP 允许复用已校验的成品，转码必须读完所有帧。切号或取消时保留可续传的原始字节。
suspend fun <A, F> exportAnimation(
    format: UgoiraExportFormat,
    active: () -> Unit,
    cached: F? = null,
    fetch: suspend () -> A,
    discard: (A) -> Unit,
    unpack: suspend (A) -> F,
    saveArchive: suspend (F, reused: Boolean) -> Unit,
    encode: suspend (F, progress: suspend (Int, Int) -> Unit) -> Unit,
    encodingStart: Int,
    report: suspend (Int) -> Unit,
): F {
    active()
    val frames = cached ?: run {
        val archive = fetch()
        active()
        try {
            unpack(archive)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            active()
            discard(archive)
            throw failure
        }
    }
    active()
    if (format == UgoiraExportFormat.ZIP) {
        saveArchive(frames, cached != null)
    } else {
        var last = encodingStart
        encode(frames) { done, count ->
            active()
            val percent = encodingStart + done * (100 - encodingStart) / count
            if (percent > last) {
                last = percent
                report(percent)
            }
        }
    }
    active()
    return frames
}

// 原图下标和产物槽位不同，单页始终占第一个文件槽。整作进度按页等权分配。
class OriginalPage(val index: Int, val total: Int, val single: Boolean) {
    val slot = if (single) 0 else index
    val count = if (single) 1 else total
    val last get() = slot + 1 == count
    val start = slot * 100 / count
    val end = (slot + 1) * 100 / count

    fun percent(done: Long, bytes: Long): Int {
        val page = if (bytes > 0) (done * 100 / bytes).toInt().coerceIn(0, 100) else 0
        return start + page * (end - start) / 100
    }

    fun fraction(done: Long, bytes: Long): Float = ((slot + done.toFloat() / bytes) / count).coerceIn(0f, 1f)
}

class OriginalPages<W, P> internal constructor(
    val work: W,
    private val pages: List<P>,
    private val indices: IntRange,
    private val single: Boolean,
) {
    suspend fun download(
        active: suspend () -> Unit,
        saved: (Int) -> Boolean = { false },
        write: suspend (OriginalPage, P) -> Unit,
    ) {
        for (index in indices) {
            active()
            val page = OriginalPage(index, pages.size, single)
            if (!saved(page.slot)) write(page, pages[index])
        }
    }
}

suspend fun <W : Any, P> resolveOriginals(
    cached: W?,
    expectedCount: Int,
    selected: Int?,
    count: (W) -> Int,
    pages: (W) -> List<P>,
    url: (P) -> String?,
    fetch: suspend () -> W,
): OriginalPages<W, P> {
    val expected = maxOf(1, expectedCount, cached?.let(count) ?: 0)
    val initial = cached?.let(pages).orEmpty()
    val ready = initial.size >= expected && if (selected == null) {
        initial.all { !url(it).isNullOrBlank() }
    } else {
        selected in initial.indices && !url(initial[selected]).isNullOrBlank()
    }
    val work = if (ready) requireNotNull(cached) else fetch()
    val resolved = if (ready) initial else pages(work)
    val indices = downloadPages(resolved.size, maxOf(expected, count(work)), selected)
    return OriginalPages(work, resolved, indices, selected != null)
}
