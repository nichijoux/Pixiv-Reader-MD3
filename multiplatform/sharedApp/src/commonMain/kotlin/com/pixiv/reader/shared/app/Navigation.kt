package com.pixiv.reader.shared.app

import androidx.compose.runtime.*
import com.pixiv.reader.core.common.parse.BackStep
import com.pixiv.reader.core.common.parse.BookStep
import com.pixiv.reader.core.common.parse.OpenTarget
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.common.parse.backStep
import com.pixiv.reader.core.common.parse.bookStep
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
        val next = destination.book()
        val step = if (next == null) BookStep.OPEN else
            bookStep(previous?.book(), stack.getOrNull(stack.lastIndex - 1)?.target?.book(), next)
        val replaced = when (step) {
            BookStep.RETURN -> return pop()
            BookStep.REPLACE -> pop()
            BookStep.STAY -> return null
            BookStep.OPEN -> null
        }
        stack.add(Entry(++counter, destination))
        return replaced
    }

    internal fun pop(): Long? {
        when (backStep(stack.isNotEmpty(), home = loggedIn && tab != "home_tab", guest = !loggedIn && offline)) {
            BackStep.POP -> return stack.removeAt(stack.lastIndex).position
            BackStep.EXIT_GUEST -> offline = false
            BackStep.HOME -> tab = "home_tab"
            else -> Unit
        }
        return null
    }
}

private fun Destination.book(): OpenTarget? = when {
    this is Destination.Reader && source.isEmpty() -> OpenTarget.Reader(id)
    this is Destination.Detail && work.isNovel -> PixivLink(PixivLinkType.NOVEL, work.id)
    else -> null
}
