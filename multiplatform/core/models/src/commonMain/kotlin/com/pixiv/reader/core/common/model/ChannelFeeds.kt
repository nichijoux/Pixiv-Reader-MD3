package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.shared.HomeFeed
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

    // 界面偏好和频道订阅可能相差一帧，切换期间不能沿用旧列表及其游标。
    fun matches(key: K, channel: FeedChannel<T>, filter: FeedFilter): Boolean =
        channels.value[key] === channel && filters[key] == rules(key, filter)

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

    companion object {
        fun <T> novels(
            scope: CoroutineScope,
            initial: NovelChannel? = null,
            failed: suspend (Boolean, Throwable) -> Unit = { _, _ -> },
            create: (NovelChannel, FeedFilter) -> FeedChannel<T>,
        ) = ChannelFeeds(
            scope, listOf(NovelChannel.RECOMMEND, NovelChannel.FOLLOW),
            initial?.takeUnless { it == NovelChannel.WATCHLIST },
            rules = NovelChannel::filter,
            failed = failed, create = create,
        )
    }

    fun more(key: K) {
        val channel = channels.value[key] ?: return
        scope.launch { channel.pages.more() }
    }
}

/** 推荐和关注独立保留首屏。切换频道可重试热词，只有推荐页下拉会主动刷新热词。 */
class HomeSession<T, Tag>(
    private val scope: CoroutineScope,
    private val fetchTags: suspend () -> List<Tag>,
    private val restoreTags: (suspend () -> List<Tag>?)? = null,
    private val trends: TrendingTags<Tag> = TrendingTags(),
    initial: HomeFeed = HomeFeed.RECOMMEND,
    failed: suspend (Boolean, Throwable) -> Unit = { _, _ -> },
    create: (HomeFeed, FeedFilter) -> FeedChannel<T>,
) {
    val channels = ChannelFeeds(scope, HomeFeed.entries, initial, failed = failed, create = create)
    val tab = channels.selected.selectState { requireNotNull(it) }
    val trendingTags = trends.tags

    fun loadTags() = trends.load(scope, restore = restoreTags, fetch = fetchTags)

    fun selectTab(target: HomeFeed) {
        channels.select(target)
        loadTags()
    }

    fun pullRefresh(target: HomeFeed = tab.value) {
        channels.load(target, refresh = true)
        if (target == HomeFeed.RECOMMEND) trends.load(scope, refresh = true, restore = restoreTags, fetch = fetchTags)
    }
}
