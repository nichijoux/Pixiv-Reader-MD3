package com.pixiv.reader.core.network.session

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * 拦截器清空 SessionManager 后，由 [SessionRepository] 同步当前账号并清理缓存。
 * 重复事件可合并，避免阻塞拦截器线程。
 */
@Singleton
class SessionEvents @Inject constructor() {

    private val _invalidations = MutableSharedFlow<Long>(
        replay = 0,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val invalidations: SharedFlow<Long> = _invalidations.asSharedFlow()

    fun notifyInvalidated(generation: Long) {
        _invalidations.tryEmit(generation)
    }
}
