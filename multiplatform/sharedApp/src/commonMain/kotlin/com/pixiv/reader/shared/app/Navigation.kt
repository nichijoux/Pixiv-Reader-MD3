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

    internal fun push(destination: Destination) {
        if (stack.lastOrNull()?.target != destination) stack.add(Entry(++counter, destination))
    }

    internal fun pop(): Long? {
        if (stack.isNotEmpty()) return stack.removeAt(stack.lastIndex).position
        if (!loggedIn) offline = false else tab = "home_tab"
        return null
    }
}
