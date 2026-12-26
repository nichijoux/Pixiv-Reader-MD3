package com.pixiv.reader.feature.fanbox.state

import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.network.fanbox.FanboxHome
import com.pixiv.reader.core.network.fanbox.FanboxSource
import com.pixiv.reader.core.network.fanbox.fanboxRules
import kotlinx.coroutines.CoroutineScope

/** 账号或 Cookie 更换时，先清空右栏，再依据新动态恢复仍可见的选择。 */
class FanboxSession(
    scope: CoroutineScope,
    site: FanboxSource,
    val postId: String? = null,
    private var version: Long,
    refreshFailed: () -> Unit,
) {
    val home = if (postId == null) FanboxHome(scope, site::posts, site::creators, refreshFailed) else null
    val article = FanboxPostController(scope, site)
    private var filter: FeedFilter? = null

    fun bind(rules: FeedFilter) {
        val next = rules.fanboxRules()
        if (next == filter) return
        filter = next
        home?.bind(next)
        article.select(postId, next)
    }

    fun select(id: String?) {
        val current = filter ?: return
        val visible = home?.posts?.value?.visiblePostId(id)
        if (visible != null && visible == article.state.value.id && article.state.value.post is FanboxPostState.Error) {
            article.retry()
        } else article.select(visible, current)
    }

    fun resume(current: Long, signedIn: Boolean) {
        if (version == current && !(signedIn && home?.posts?.value?.expired == true)) return
        version = current
        val rules = filter ?: return
        article.select(postId, rules, newSession = true)
        home?.reloadSession()
    }
}
