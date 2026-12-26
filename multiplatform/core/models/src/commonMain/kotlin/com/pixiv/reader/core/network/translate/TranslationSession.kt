package com.pixiv.reader.core.network.translate

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

interface TranslationClient {
    val settings: StateFlow<TranslationSettings>
    fun language(settings: TranslationSettings): String
    fun host(settings: TranslationSettings): String?
    fun browserUrl(text: String, language: String): String
    suspend fun translate(text: String, language: String, approved: TranslationSettings? = null): String
}

enum class TranslationFailure { SETTINGS, EMPTY, SERVICE }

// 只保留分类。服务端的原始异常可能带有密钥、请求文本或自定义端点的查询参数。
class TranslationException(val failure: TranslationFailure) : IllegalStateException(failure.name)

fun Exception.translationFailure() = when (this) {
    is CancellationException -> throw this
    is TranslationException -> failure
    is IllegalArgumentException -> TranslationFailure.SETTINGS
    else -> TranslationFailure.SERVICE
}

fun displayTranslationHost(host: String?): String? = host?.takeIf {
    it.isNotBlank() && it.length <= 260 && it.all { ch -> ch.isLetterOrDigit() || ch in ".:-_[]" }
}

data class TranslationState(
    val provider: TranslationProvider,
    val targetLang: String,
    val endpointHost: String?,
    val revision: Long,
    val confirming: Boolean = false,
    val enabled: Boolean = false,
    val index: Int = 0,
    val count: Int = 0,
    val original: String = "",
    val translated: String? = null,
    val loading: Boolean = false,
    val failure: TranslationFailure? = null,
) {
    val failed get() = failure != null
    override fun toString() = "TranslationState(enabled=$enabled, index=$index, count=$count)"
}

/** 每份简介或每章持有一个实例，由界面线程驱动。授权、短缓存和请求共同绑定到同一份源内容。 */
open class TranslationSession<S : Any>(
    protected val scope: CoroutineScope,
    private val settings: StateFlow<TranslationSettings>,
    private val currentSource: () -> S?,
    private val language: (TranslationSettings) -> String,
    private val endpointHost: (TranslationSettings) -> String?,
    private val translate: suspend (String, TranslationSettings, String) -> String,
    private val current: () -> Boolean = { true },
) {
    private var config = settings.value
    private var source: S? = null
    private var request: Job? = null
    private var sequence = 0L
    private val results = linkedMapOf<Pair<Int, String>, String>()
    private val mutable = MutableStateFlow(disclosure(0))
    val state = mutable.asStateFlow()

    private fun disclosure(revision: Long) = TranslationState(
        config.providerEnum, language(config), displayTranslationHost(endpointHost(config)), revision,
    )

    fun refreshConsent(): Boolean {
        if (!current() || settings.value != config || language(config) != state.value.targetLang ||
            (source != null && currentSource() !== source)
        ) {
            stop()
            return false
        }
        return true
    }

    fun requestConsent() {
        if (!refreshConsent() || state.value.enabled || state.value.confirming) return
        source = currentSource() ?: return
        mutable.value = state.value.copy(confirming = true)
    }

    fun dismiss(revision: Long) {
        if (state.value.confirming && revision == state.value.revision) stop()
    }

    fun confirm(revision: Long): S? {
        if (!state.value.confirming || revision != state.value.revision || !refreshConsent()) return null
        mutable.value = state.value.copy(confirming = false, enabled = true, loading = true)
        return source
    }

    protected open fun onStop() = Unit

    fun stop() {
        sequence++
        request?.cancel()
        request = null
        source = null
        results.clear()
        onStop()
        config = settings.value
        mutable.value = disclosure(state.value.revision + 1)
    }

    fun retry() {
        val last = state.value
        if (last.failed) show(last.original, last.index, last.count)
    }

    fun show(text: String, index: Int = 0, count: Int = 1, delayMs: Long = 0) {
        if (!state.value.enabled || !refreshConsent()) return
        val id = ++sequence
        request?.cancel()
        val key = index to text
        val cached = results.remove(key)?.also { results[key] = it }
        val selected = state.value.copy(
            original = text, translated = cached, index = index, count = count,
            loading = text.isNotBlank() && cached == null, failure = null,
        )
        mutable.value = selected
        if (!selected.loading) return
        val approved = config
        request = scope.launch {
            try {
                if (delayMs > 0) delay(delayMs)
                if (id != sequence || !refreshConsent()) return@launch
                val translated = translate(text, approved, selected.targetLang)
                currentCoroutineContext().ensureActive()
                if (id != sequence || !refreshConsent()) return@launch
                if (translated.isBlank()) throw TranslationException(TranslationFailure.EMPTY)
                results[key] = translated
                if (results.size > 16) results.remove(results.keys.first())
                mutable.value = selected.copy(translated = translated, loading = false)
            } catch (cancel: CancellationException) {
                if (id == sequence) stop()
                throw cancel
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                if (id == sequence && refreshConsent()) {
                    mutable.value = selected.copy(loading = false, failure = error.translationFailure())
                }
            }
        }
    }
}
