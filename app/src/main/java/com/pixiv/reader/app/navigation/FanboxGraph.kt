package com.pixiv.reader.app.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.pixiv.reader.feature.fanbox.ui.FanboxHomeRoute
import com.pixiv.reader.feature.fanbox.ui.FanboxPostRoute
import com.pixiv.reader.feature.fanbox.ui.FanboxWebRoute

internal fun NavGraphBuilder.fanboxGraph(navigator: AppNavigator) {
    composable(ROUTE_FANBOX_HOME) {
        FanboxHomeRoute(
            onBack = navigator::back,
            onOpenPost = { navigator.open("fanbox_post/$it") },
            onOpenWeb = navigator::openFanboxWeb,
            onOpenImage = navigator::openImage,
        )
    }
    composable(
        route = ROUTE_FANBOX_POST,
        arguments = listOf(navArgument("postId") { type = NavType.StringType }),
    ) {
        FanboxPostRoute(
            onBack = navigator::back,
            onOpenWeb = navigator::openFanboxWeb,
            onOpenImage = navigator::openImage,
        )
    }
    composable(
        route = ROUTE_FANBOX_WEB,
        arguments = listOf(nullableStringArg("url"), nullableStringArg("title")),
    ) { backStackEntry ->
        FanboxWebRoute(
            url = backStackEntry.arguments?.getString("url"),
            title = backStackEntry.arguments?.getString("title"),
            onBack = navigator::back,
        )
    }
}
