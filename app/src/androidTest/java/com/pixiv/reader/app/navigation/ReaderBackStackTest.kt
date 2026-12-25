package com.pixiv.reader.app.navigation

import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.pixiv.reader.app.internalIntent
import com.pixiv.reader.core.common.parse.PixivUrlParser
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ReaderBackStackTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun supportedTargetsRoundTripThroughSanitizedAndroidIntents() {
        for (input in listOf("https://pixiv.net/i/42", "pixiv://downloads", "pixiv://manga_series/3",
            "pixiv://reader/0 pixiv://reader/42 https://pixiv.net/i/43", "pixiv://user/9",
            "pixiv://tag/C+%2B%20%2F%20%E6%98%9F", "pixiv://novel/44", "pixiv://series/22")) {
            val target = requireNotNull(PixivUrlParser.target(input))
            val intent = target.internalIntent()
            assertEquals(android.content.Intent.ACTION_VIEW, intent.action)
            assertEquals(0, intent.flags)
            assertEquals(null, intent.extras)
            assertEquals(target, PixivUrlParser.target(requireNotNull(intent.dataString)))
        }
    }

    @Test fun sameBookUsesItsPreviousPageAndDoubleBackKeepsMain() {
        lateinit var navigator: AppNavigator
        compose.setContent {
            val nav = rememberNavController()
            navigator = remember(nav) { AppNavigator(nav) }
            NavHost(nav, startDestination = ROUTE_MAIN) {
                composable(ROUTE_MAIN) {}
                composable<NovelDestination> {}
                composable<ReaderDestination> {}
            }
        }
        compose.runOnIdle { navigator.openNovel(12) }
        compose.runOnIdle { navigator.openReaderFromNovel(12) }
        compose.runOnIdle { navigator.openNovelFromReader(12) }
        compose.runOnIdle {
            assertEquals(NovelDestination(12), navigator.nav.currentBackStackEntry!!.toRoute<NovelDestination>())
            assertEquals(ROUTE_MAIN, navigator.nav.previousBackStackEntry?.destination?.route)
            navigator.back()
            navigator.back()
        }
        compose.runOnIdle {
            assertEquals(ROUTE_MAIN, navigator.nav.currentDestination?.route)
            assertEquals(null, navigator.nav.previousBackStackEntry)
        }
    }

    @Test fun chapterChangesPreserveDirectionAndReturnToOpeningNovel() {
        lateinit var navigator: AppNavigator
        compose.setContent {
            val nav = rememberNavController()
            navigator = remember(nav) { AppNavigator(nav) }
            NavHost(nav, startDestination = NovelDestination(5)) {
                composable<NovelDestination> {}
                composable<ReaderDestination> {}
            }
        }
        compose.runOnIdle { navigator.openReaderFromNovel(5) }
        for (route in listOf(ReaderDestination(6), ReaderDestination(7), ReaderDestination(6, toEnd = true))) {
            compose.runOnIdle { navigator.replaceReader(route.novelId, route.toEnd) }
            compose.runOnIdle {
                assertEquals(route, navigator.nav.currentBackStackEntry!!.toRoute<ReaderDestination>())
                assertEquals(NovelDestination(5), navigator.nav.previousBackStackEntry!!.toRoute<NovelDestination>())
            }
        }
        compose.runOnIdle { navigator.back() }
        compose.runOnIdle {
            assertEquals(NovelDestination(5), navigator.nav.currentBackStackEntry!!.toRoute<NovelDestination>())
        }
    }
}
