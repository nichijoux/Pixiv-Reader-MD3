package com.pixiv.reader.app.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.pixiv.reader.feature.comic.ui.ComicHomeRoute
import com.pixiv.reader.feature.comic.ui.ComicReaderRoute
import com.pixiv.reader.feature.comic.ui.ComicSearchRoute
import com.pixiv.reader.feature.comic.ui.ComicWorkDetailRoute

internal fun NavGraphBuilder.comicGraph(navigator: AppNavigator) {
    composable(ROUTE_COMIC_HOME) {
        ComicHomeRoute(
            onBack = navigator::back,
            onOpenWork = navigator::openComicWork,
            onOpenSearch = { navigator.open(ROUTE_COMIC_SEARCH) },
        )
    }
    composable(ROUTE_COMIC_WORK, arguments = listOf(longArg("workId"))) {
        ComicWorkDetailRoute(
            onBack = navigator::back,
            onOpenReader = { navigator.open("comic_reader/$it") },
        )
    }
    // 下一话用 popUpTo 替换栈，避免阅读器无限压栈
    composable(ROUTE_COMIC_READER, arguments = listOf(longArg("episodeId"))) {
        ComicReaderRoute(
            onBack = navigator::back,
            onOpenNext = { episodeId ->
                navigator.nav.navigate("comic_reader/$episodeId") {
                    popUpTo(ROUTE_COMIC_READER) { inclusive = true }
                }
            },
        )
    }
    composable(ROUTE_COMIC_SEARCH) {
        ComicSearchRoute(onBack = navigator::back, onOpenWork = navigator::openComicWork)
    }
}
