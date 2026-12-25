package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.network.search.SourceResults
import com.pixiv.reader.core.network.search.SourceSearchException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ReverseSearchError {
    data object RateLimited : ReverseSearchError
    data object InvalidApiKey : ReverseSearchError
    data object EmptyImage : ReverseSearchError
    data class Generic(val detail: String) : ReverseSearchError
}

data class ReverseSearchState<I>(
    val selected: I? = null,
    val busy: Boolean = false,
    val result: SourceResults? = null,
    val error: ReverseSearchError? = null,
)

class ReverseSearchSession<I : Any>(private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(ReverseSearchState<I>())
    val state = mutable.asStateFlow()
    private var request: Job? = null

    fun invalidSelection() {
        request?.cancel()
        mutable.value = ReverseSearchState(error = ReverseSearchError.EmptyImage)
    }

    // 只接收宿主已授权的图片。再次提交同图时合并，换图后旧结果和额度一并失效。
    fun submit(image: I, search: suspend (I) -> SourceResults) {
        if (mutable.value.busy && mutable.value.selected == image) return
        request?.cancel()
        val loading = ReverseSearchState(selected = image, busy = true)
        mutable.value = loading
        request = scope.launch {
            try {
                val result = search(image)
                ensureActive()
                mutable.value = loading.copy(busy = false, result = result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                val error = when ((e as? SourceSearchException)?.status) {
                    SourceSearchException.EMPTY_IMAGE -> ReverseSearchError.EmptyImage
                    429, -2 -> ReverseSearchError.RateLimited
                    401, 403, -1 -> ReverseSearchError.InvalidApiKey
                    else -> ReverseSearchError.Generic("")
                }
                mutable.value = loading.copy(busy = false, error = error)
            } finally {
                if (mutable.value === loading) mutable.value = loading.copy(busy = false)
            }
        }
    }
}
