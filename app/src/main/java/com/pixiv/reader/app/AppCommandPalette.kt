package com.pixiv.reader.app

import android.net.Uri
import androidx.compose.runtime.Composable
import com.pixiv.reader.app.navigation.AppNavigator
import com.pixiv.reader.core.ui.component.command.CommandPaletteDialog

@Composable
internal fun AppCommandPalette(
    navigator: AppNavigator,
    signedIn: Boolean,
    onDownloads: () -> Unit,
    onDismiss: () -> Unit,
) {
    val navController = navigator.nav
    val cmdActions = tabletCommands(signedIn) { target ->
        when (target) {
            CommandTarget.SEARCH -> navController.navigate("main?sn=discover")
            CommandTarget.BOOKMARKS -> navController.navigate(com.pixiv.reader.app.navigation.ROUTE_BOOKMARKS) { launchSingleTop = true }
            CommandTarget.DOWNLOADS -> onDownloads()
            CommandTarget.READ_LATER -> navController.navigate(com.pixiv.reader.app.navigation.ROUTE_READ_LATER) { launchSingleTop = true }
            CommandTarget.HISTORY -> navController.navigate(com.pixiv.reader.app.navigation.ROUTE_HISTORY) { launchSingleTop = true }
            CommandTarget.WATCHLIST -> navController.navigate(com.pixiv.reader.app.navigation.ROUTE_WATCHLIST) { launchSingleTop = true }
            CommandTarget.NOTIFICATIONS -> navController.navigate(com.pixiv.reader.app.navigation.ROUTE_NOTIFICATION) { launchSingleTop = true }
            CommandTarget.BLOCKED -> navController.navigate(com.pixiv.reader.app.navigation.ROUTE_BLOCKED) { launchSingleTop = true }
            CommandTarget.COMIC -> navController.navigate(com.pixiv.reader.app.navigation.ROUTE_COMIC_HOME) { launchSingleTop = true }
            CommandTarget.FANBOX -> navController.navigate(com.pixiv.reader.app.navigation.ROUTE_FANBOX_HOME) { launchSingleTop = true }
        }
    }
    CommandPaletteDialog(
        actions = cmdActions,
        signedIn = signedIn,
        onDismiss = onDismiss,
        onOpenIllust = navigator::openIllust,
        onOpenNovel = navigator::openNovel,
        onOpenUser = navigator::openUser,
        onOpenSeries = navigator::openSeries,
        onOpenMangaSeries = navigator::openMangaSeries,
        onSearchKeyword = { kw -> navController.navigate("main?search=${Uri.encode(kw)}") },
    )
}
