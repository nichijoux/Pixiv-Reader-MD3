package com.pixiv.reader.shared.app

import androidx.compose.runtime.*
import com.pixiv.reader.core.common.parse.BackStep
import com.pixiv.reader.shared.design.MainNavigation
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.browse.BrowseState

internal class Entry(val position: Long, val target: Destination) {
    val listing = (target as? Destination.Listing)?.let { BrowseState(it.query) }
}

class ReaderNavigation(private val loggedIn: Boolean) {
    private var counter = 0L
    internal val stack = mutableStateListOf<Entry>()
    internal val main = MainNavigation(if (loggedIn) MainTab.HOME else MainTab.ME)
    internal val tab get() = main.tab.route
    internal var offline by mutableStateOf(false)
    internal var palette by mutableStateOf(false)
    private val listings = mutableMapOf<MainTab, BrowseState>()

    internal fun listing(tab: MainTab = main.tab): BrowseState? {
        val feed = tab.initial ?: return null
        return listings.getOrPut(tab) { BrowseState(Query(feed)) }
    }

    internal fun viewerListing(viewer: Destination.Viewer): BrowseState? {
        val source = stack.getOrNull(stack.lastIndex - 1)
        val detail = source?.target as? Destination.Detail
        if (detail == null) {
            val page = if (source == null) listing() else source.listing
            return page?.takeIf { it.selection?.key == viewer.work.key }
        }
        // 窄窗在列表和查看器之间多一层详情，详情内跳转的关联作品不能借用原列表。
        if (!detail.work.isImage || detail.work.key != viewer.work.key) return null
        return stack.getOrNull(stack.lastIndex - 2)?.listing?.takeIf { it.selection == null }
    }

    private fun syncSearch() {
        main.restoreSearch(stack.lastOrNull()?.listing?.takeIf { it.isDiscover }?.initial)
    }

    // 在线换章只保留当前章节，返回被替换的槽位，便于宿主同时释放保存的 Compose 状态。
    internal fun push(destination: Destination): Long? {
        val previous = stack.lastOrNull()?.target
        if (previous == destination) return null
        if (destination is Destination.Listing) {
            val page = destination.query.page()
            if (page == BrowsePage.FEED || page == BrowsePage.USER_WORKS && !loggedIn) return null
        }
        return destination.followBook(
            current = previous.onlineBook(),
            previous = stack.getOrNull(stack.lastIndex - 1)?.target.onlineBook(),
            back = ::pop,
        ) { replace ->
            val removed = if (replace) pop() else null
            stack.add(Entry(++counter, destination))
            syncSearch()
            removed
        }
    }

    internal fun pop(): Long? {
        when (main.back(stack.isNotEmpty(), fromPage = true, guest = !loggedIn && offline, signedIn = loggedIn)) {
            BackStep.POP -> {
                val removed = stack.removeAt(stack.lastIndex)
                syncSearch()
                return removed.position
            }
            BackStep.EXIT_GUEST -> offline = false
            else -> Unit
        }
        return null
    }
}
