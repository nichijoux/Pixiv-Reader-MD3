package com.pixiv.reader.core.network.fanbox

import com.pixiv.reader.core.common.SiteSection
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.model.PageWindow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FanboxFeedPage(val items: List<FanboxPostPreview>, val cursor: String?)

data class FanboxPosts(
    val items: List<FanboxPostPreview> = emptyList(),
    val cursor: String? = null,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val refreshing: Boolean = false,
    val failed: Boolean = false,
    val expired: Boolean = false,
) {
    fun visiblePostId(id: String?) = id?.takeIf { target -> !expired && items.any { it.id == target } }
}

fun FeedFilter.fanboxRules() = FeedFilter(
    content = ContentFilterConfig(hideR18 = content.hideR18), mutedTags = mutedTags, blockedUsers = blockedUsers,
)

fun FeedFilter.acceptsFanboxPost(post: FanboxPostPreview): Boolean =
    accepts(post.hasAdultContent, false, false, post.user?.userId?.toLongOrNull(), post.tags.orEmpty()) { it }

class FanboxHome(
    private val scope: CoroutineScope,
    private val fetchPosts: suspend (String?) -> FanboxFeedPage?,
    private val fetchCreators: suspend () -> List<FanboxCreatorPreview>,
    private val refreshFailed: () -> Unit,
) {
    private val _posts = MutableStateFlow(FanboxPosts())
    val posts = _posts.asStateFlow()
    val creators = SiteSection<List<FanboxCreatorPreview>>(scope, refreshFailed)
    private var rules: FeedFilter? = null
    private var job: Job? = null
    private val visited = mutableSetOf<String>()
    private val known = mutableSetOf<String>()

    fun bind(filter: FeedFilter, newSession: Boolean = false) {
        val next = filter.fanboxRules()
        if (rules == next && !newSession) return
        val reloadCreators = newSession || rules == null || rules?.blockedUsers != next.blockedUsers ||
            rules?.content?.hideR18 != next.content.hideR18
        rules = next
        job?.cancel()
        job = null
        _posts.value = FanboxPosts()
        visited.clear()
        known.clear()
        load()
        if (reloadCreators) {
            creators.reset()
            loadCreators(false)
        }
    }

    fun loadCreators(refresh: Boolean) {
        val filter = rules ?: return
        creators.load(refresh) {
            fetchCreators().filter { creator ->
                (!filter.content.hideR18 || !creator.hasAdultContent) &&
                    creator.user?.userId?.toLongOrNull() !in filter.blockedUsers
            }
        }
    }

    fun reloadSession() {
        bind(rules ?: return, newSession = true)
    }

    fun retry() {
        if (posts.value.expired) reloadSession()
        else load(more = posts.value.cursor != null && posts.value.failed)
    }

    fun refreshPosts() = load(refresh = true)
    fun loadMorePosts() = load(more = true)

    private fun load(more: Boolean = false, refresh: Boolean = false) {
        if (job?.isActive == true || posts.value.expired) return
        val filter = rules ?: return
        val before = posts.value
        val cursor = if (more) before.cursor ?: return else null
        val keep = refresh && before.items.isNotEmpty()
        _posts.value = before.copy(loading = !more && !keep, refreshing = keep, loadingMore = more, failed = false)
        job = scope.launch {
            val window = PageWindow<FanboxPostPreview, String>(
                cursor, if (more) visited else emptySet(), if (more) known else emptySet(),
                FanboxPostPreview::id, filter::acceptsFanboxPost,
            )
            try {
                while (true) {
                    val page = fetchPosts(window.cursor)
                    ensureActive()
                    if (page == null) {
                        visited.clear()
                        known.clear()
                        _posts.value = FanboxPosts(loading = false, expired = true)
                        return@launch
                    }
                    if (!window.append(page.items, page.cursor)) break
                }
                if (!more) {
                    visited.clear()
                    known.clear()
                }
                visited.addAll(window.consumed)
                known.addAll(window.keys)
                _posts.value = FanboxPosts(
                    if (more) before.items + window.items else window.items, window.cursor, loading = false,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ensureActive()
                _posts.value = before.copy(loading = false, failed = !keep)
                if (keep) refreshFailed()
            }
        }
    }
}
