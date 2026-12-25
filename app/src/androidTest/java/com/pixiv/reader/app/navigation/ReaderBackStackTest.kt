package com.pixiv.reader.app.navigation

import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ReaderBackStackTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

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
