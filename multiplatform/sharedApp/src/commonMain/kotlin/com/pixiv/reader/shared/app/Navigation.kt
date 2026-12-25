package com.pixiv.reader.shared.app

import androidx.compose.runtime.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.browse.BrowseState

internal class Entry(val position: Long, val target: Destination) {
    val listing = (target as? Destination.Listing)?.let { BrowseState(it.query) }
}

class ReaderNavigation(private val loggedIn: Boolean) {
    private var counter = 0L
    internal val stack = mutableStateListOf<Entry>()
    internal var tab by mutableStateOf(if (loggedIn) "home_tab" else "me_tab")
    internal var offline by mutableStateOf(false)
    internal var profileReselect by mutableIntStateOf(0)
    internal var palette by mutableStateOf(false)
    internal val tabs = mapOf(
        "home_tab" to BrowseState(Query(Feed.HOME)),
        "manga_tab" to BrowseState(Query(Feed.HOME)),
        "novel_tab" to BrowseState(Query(Feed.NOVELS)),
        "follow_tab" to BrowseState(Query(Feed.ALL_FOLLOWING)),
    )

    // 在线换章只保留当前章节，返回被替换的槽位，便于宿主同时释放保存的 Compose 状态。
    internal fun push(destination: Destination): Long? {
        val previous = stack.lastOrNull()?.target
        if (previous == destination) return null
        val replaced = if (destination is Destination.Reader && previous is Destination.Reader &&
            destination.source.isEmpty() && previous.source.isEmpty() && destination.id != previous.id
        ) pop() else null
        stack.add(Entry(++counter, destination))
        return replaced
    }

    internal fun pop(): Long? {
        if (stack.isNotEmpty()) return stack.removeAt(stack.lastIndex).position
        if (!loggedIn) offline = false else tab = "home_tab"
        return null
    }
}
