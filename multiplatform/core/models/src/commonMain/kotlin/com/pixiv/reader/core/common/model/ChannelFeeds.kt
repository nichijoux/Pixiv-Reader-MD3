package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.config.FeedFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 偏好尚未送达时先记住下拉意图。只重建过滤条件受影响的频道，切换标签不会丢掉其余页的游标。 */
class ChannelFeeds<K : Any, T>(
    private val scope: CoroutineScope,
    private val keys: Collection<K>,
    initial: K?,
    private val rules: (K, FeedFilter) -> FeedFilter = { _, filter -> filter.withoutNovelLanguage() },
    private val failed: suspend (hasContent: Boolean, error: Throwable) -> Unit = { _, _ -> },
    private val create: (K, FeedFilter) -> FeedChannel<T>,
) {
    private val requests = FeedRequests<K>()
    private val filters = mutableMapOf<K, FeedFilter>()
    private val pendingPulls = mutableSetOf<K>()
    private val channels = MutableStateFlow<Map<K, FeedChannel<T>>>(emptyMap())
    private val active = MutableStateFlow(initial)
    val selected = active.asStateFlow()
    val refreshing = requests.refreshing
    val feeds = channels.asStateFlow()

    fun bind(filter: FeedFilter) {
        for (key in keys) {
            val next = rules(key, filter)
            if (filters[key] == next) continue
            filters[key] = next
            requests.cancel(key)
            channels.value[key]?.invalidate()
            channels.value += key to create(key, next)
            val pull = pendingPulls.remove(key)
            if (key == active.value || pull) load(key, refresh = pull)
        }
    }

    fun select(key: K?) {
        active.value = key
        if (key != null) load(key)
    }

    fun load(key: K, refresh: Boolean = false, force: Boolean = false) {
        val channel = channels.value[key]
        if (channel == null) {
            if (refresh && key in keys) pendingPulls += key
            return
        }
        channel.submit(requests, scope, key, refresh, force) { error ->
            failed(channel.pages.state.value.items.isNotEmpty(), error)
        }
    }

    fun more(key: K) {
        val channel = channels.value[key] ?: return
        scope.launch { channel.pages.more() }
    }
}
