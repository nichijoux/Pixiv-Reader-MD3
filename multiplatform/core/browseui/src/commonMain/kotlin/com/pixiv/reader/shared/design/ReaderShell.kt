package com.pixiv.reader.shared.design

import com.pixiv.reader.core.common.config.Tour
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pixiv.reader.core.common.model.TagType
import com.pixiv.reader.core.common.parse.BackStep
import com.pixiv.reader.core.common.parse.backStep
import com.pixiv.reader.feature.onboarding.ui.AppTourHost
import com.pixiv.reader.shared.MainTab
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.feed

@Stable
class MainNavigation(
    initial: MainTab = MainTab.HOME,
    search: Query? = null,
    sequence: Int = 0,
) {
    var tab by mutableStateOf(initial)
        private set
    var discovery by mutableStateOf(search)
        private set
    var searchSequence by mutableIntStateOf(sequence)
        private set
    private val visited = mutableStateListOf<String>().apply { if (search == null) add(initial.route) }
    val visitedTabs: List<String> get() = visited
    private val repeats = mutableStateMapOf<MainTab, Int>()
    val searching get() = discovery != null
    val route get() = if (searching) MainTab.DISCOVER else tab.route

    fun reselectKey(page: MainTab) = repeats[page] ?: 0

    fun switchTo(page: MainTab) {
        if (page.route !in visited) visited.add(page.route)
        tab = page
        discovery = null
    }

    fun select(page: MainTab, reselect: (MainTab) -> Unit) {
        if (searching || page != tab) switchTo(page)
        else {
            repeats[page] = reselectKey(page) + 1
            reselect(page)
        }
    }

    fun search(text: String = "", type: TagType = TagType.ILLUST) {
        if (text.isNotEmpty()) searchSequence++
        discovery = Query(type.search.feed, text = text)
    }

    // 桌面发现页有独立栈槽。弹出详情时恢复原搜索，不重新提交同一关键词。
    fun restoreSearch(query: Query?) {
        discovery = query
    }

    fun back(canPop: Boolean, fromPage: Boolean, guest: Boolean = false, signedIn: Boolean = true): BackStep {
        val step = backStep(canPop, searching, fromPage, signedIn && tab != MainTab.HOME, guest)
        when (step) {
            BackStep.CLOSE_SEARCH -> switchTo(tab)
            BackStep.HOME -> switchTo(MainTab.HOME)
            else -> Unit
        }
        return step
    }
}

@Composable
fun ReaderShell(
    navigation: MainNavigation,
    showTour: Boolean = LocalReaderTours.current.visible(Tour.MAIN),
    onFinishTour: () -> Unit = {},
    onLeaveSearch: (MainTab) -> Unit = {},
    onReselect: (MainTab) -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val tours = LocalReaderTours.current
    val active = showTour && !navigation.searching
    AppTourHost(
        active = active,
        onRequireTab = { route ->
            if (navigation.route != route) navigation.switchTo(MainTab.from(route))
        },
        onFinish = {
            tours.finish(Tour.MAIN)
            onFinishTour()
        },
    ) {
        TabletScaffold(
            selectedRoute = navigation.route,
            keepBottomBarVisible = active,
            onSelect = { route ->
                val next = MainTab.from(route)
                val leaving = navigation.searching
                navigation.select(next, onReselect)
                if (leaving) onLeaveSearch(next)
            },
            content = content,
        )
    }
}
