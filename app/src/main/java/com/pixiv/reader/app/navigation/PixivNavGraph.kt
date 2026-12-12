package com.pixiv.reader.app.navigation

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDeepLink
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import androidx.compose.runtime.rememberCoroutineScope
import com.pixiv.reader.app.download.retryDownload
import com.pixiv.reader.app.wallpaper.AutoWallpaperScheduler
import com.pixiv.reader.core.common.model.TagType
import com.pixiv.reader.core.ui.component.detail.LocalNavAnimatedVisibilityScope
import com.pixiv.reader.core.ui.component.layout.FullscreenImageRoute
import com.pixiv.reader.core.ui.theme.pixivHeroNavEnter
import com.pixiv.reader.core.ui.theme.pixivHeroNavExit
import com.pixiv.reader.core.ui.theme.pixivHeroNavPopEnter
import com.pixiv.reader.core.ui.theme.pixivHeroNavPopExit
import com.pixiv.reader.core.ui.theme.pixivNavEnter
import com.pixiv.reader.core.ui.theme.pixivNavExit
import com.pixiv.reader.core.ui.theme.pixivNavPopEnter
import com.pixiv.reader.core.ui.theme.pixivNavPopExit
import com.pixiv.reader.feature.auth.AuthRoute
import com.pixiv.reader.feature.bookmark.BookmarkRoute
import com.pixiv.reader.core.comment.ui.CommentListRoute
import com.pixiv.reader.feature.discover.ui.AiRankingRoute
import com.pixiv.reader.feature.discover.ui.EraRankingRoute
import com.pixiv.reader.feature.discover.ui.PixivisionRoute
import com.pixiv.reader.feature.discover.ui.ReverseSearchRoute
import com.pixiv.reader.feature.discover.ui.UserRankingRoute
import com.pixiv.reader.feature.discover.ui.WallpaperRankingRoute
import com.pixiv.reader.feature.illust.IllustBookmarkUsersRoute
import com.pixiv.reader.feature.illust.IllustDetailRoute
import com.pixiv.reader.feature.fanbox.ui.FanboxHomeRoute
import com.pixiv.reader.feature.fanbox.ui.FanboxPostRoute
import com.pixiv.reader.feature.fanbox.ui.FanboxWebRoute
import com.pixiv.reader.feature.comic.ui.ComicHomeRoute
import com.pixiv.reader.feature.comic.ui.ComicReaderRoute
import com.pixiv.reader.feature.comic.ui.ComicSearchRoute
import com.pixiv.reader.feature.comic.ui.ComicWorkDetailRoute
import com.pixiv.reader.feature.manga.IllustRankingRoute
import com.pixiv.reader.feature.manga.MangaRankingRoute
import com.pixiv.reader.feature.manga.MangaSeriesRoute
import com.pixiv.reader.feature.notification.NotificationGroupRoute
import com.pixiv.reader.feature.notification.NotificationRoute
import com.pixiv.reader.feature.novel.ui.NovelDetailRoute
import com.pixiv.reader.feature.novel.ui.NovelRankingRoute
import com.pixiv.reader.feature.novel.ui.NovelSeriesRoute
import com.pixiv.reader.feature.onboarding.ui.IllustDetailTourHost
import com.pixiv.reader.feature.onboarding.ui.NovelDetailTourHost
import com.pixiv.reader.feature.reader.ui.ReaderRoute
import com.pixiv.reader.feature.user.ui.BlockedRoute
import com.pixiv.reader.feature.user.ui.DownloadsRoute
import com.pixiv.reader.feature.user.ui.HistoryRoute
import com.pixiv.reader.feature.user.ui.MeSettingsCategory
import com.pixiv.reader.feature.user.ui.MeSettingsRoute
import com.pixiv.reader.feature.user.ui.ReadLaterRoute
import com.pixiv.reader.feature.user.ui.UserBookmarksRoute
import com.pixiv.reader.feature.user.ui.UserFollowingRoute
import com.pixiv.reader.feature.user.ui.UserRoute
import com.pixiv.reader.feature.viewer.ViewerRoute
import com.pixiv.reader.feature.watchlist.WatchlistRoute
import com.pixiv.reader.feature.watchlist.WatchlistSegment
import kotlinx.coroutines.launch

const val ROUTE_AUTH = "auth"
const val ROUTE_ADD_ACCOUNT = "add_account"
const val ROUTE_MAIN = "main"

// search 为跨 Tab 搜索词，sn=1 表示小说标签
private const val MAIN_ROUTE_PATTERN = "main?search={search}&sn={sn}"

const val ROUTE_ILLUST = "illust/{illustId}"
const val ROUTE_ILLUST_BOOKMARK_USERS = "illust_bookmark_users/{illustId}"
const val ROUTE_VIEWER = "viewer/{illustId}?page={page}"
const val ROUTE_NOVEL = "novel/{novelId}"
const val ROUTE_COMMENTS = "comments/{type}/{targetId}"

/** toEnd=true 时定位到文档末尾（系列上一章尾页翻入）。 */
const val ROUTE_READER = "reader/{novelId}?toEnd={toEnd}"

const val ROUTE_USER = "user/{userId}"
const val ROUTE_USER_BOOKMARKS = "user_bookmarks/{userId}"
const val ROUTE_USER_FOLLOWING = "user_following/{userId}"
const val ROUTE_NOVEL_SERIES = "novel_series/{seriesId}"
const val ROUTE_MANGA_SERIES = "illust_series/{seriesId}"
const val ROUTE_PIXIVISION = "pixivision"
const val ROUTE_USER_RANKING = "user_ranking"
const val ROUTE_AI_RANKING = "ai_ranking"
const val ROUTE_ERA_RANKING = "era_ranking"
const val ROUTE_WALLPAPER_RANKING = "wallpaper_ranking"
const val ROUTE_REVERSE_SEARCH = "reverse_search?uri={uri}"
const val ROUTE_HISTORY = "history"
const val ROUTE_BOOKMARKS = "bookmarks"
const val ROUTE_WATCHLIST = "watchlist"
const val ROUTE_READ_LATER = "read_later"
const val ROUTE_NOTIFICATION = "notifications"
const val ROUTE_NOTIFICATION_GROUP = "notification_group/{groupId}?title={title}"
const val ROUTE_BLOCKED = "blocked"
const val ROUTE_DOWNLOADS = "downloads"
const val ROUTE_MANGA_RANKING = "manga_ranking"
const val ROUTE_ILLUST_RANKING = "illust_ranking"
const val ROUTE_NOVEL_RANKING = "novel_ranking"
const val ROUTE_IMAGE_PREVIEW = "image_preview?url={url}&title={title}"
const val ROUTE_LOCAL_READER = "local_reader/{novelId}/{format}?scope={scope}"
const val ROUTE_FANBOX_HOME = "fanbox_home"
const val ROUTE_FANBOX_POST = "fanbox_post/{postId}"
const val ROUTE_FANBOX_WEB = "fanbox_web?url={url}&title={title}"
const val ROUTE_COMIC_HOME = "comic_home"
const val ROUTE_COMIC_WORK = "comic_work/{workId}"
const val ROUTE_COMIC_READER = "comic_reader/{episodeId}"
const val ROUTE_COMIC_SEARCH = "comic_search"
const val ROUTE_SETTINGS = "settings/{category}"

/**
 * 应用根导航：除 main 外全部全屏隐藏底栏；内层 Tab 须经 MainShell 回调上抛至顶层路由。
 * 深链 scheme 为 `pixiv://`（illust/novel/reader/user/downloads）；OAuth 回调 `pixiv://account/login` 由 MainActivity 拦截。
 */
@Composable
fun PixivNavGraph(
    activeUid: Long,
    onboardingComplete: Boolean,
    onCompleteOnboarding: () -> Unit,
    onLogout: () -> Unit,
    navController: NavHostController = rememberNavController(),
    pendingDeepLink: Intent? = null,
    onDeepLinkHandled: (Intent) -> Unit = {},
    illustDetailTourComplete: Boolean = true,
    onCompleteIllustDetailTour: () -> Unit = {},
    novelDetailTourComplete: Boolean = true,
    onCompleteNovelDetailTour: () -> Unit = {},
    onResetDetailTours: () -> Unit = {},
) {
    // startDestination 只在首次装配确定，后续登录态变化通过替换返回栈切换；实景引导在登录进入主壳后展示
    val rootRoute = if (activeUid > 0L) ROUTE_MAIN else ROUTE_AUTH
    var previousUid by rememberSaveable { mutableLongStateOf(activeUid) }
    val startDestination = rememberSaveable { rootRoute }
    val rootRoutePattern = if (rootRoute == ROUTE_MAIN) MAIN_ROUTE_PATTERN else rootRoute
    var tourReplayKey by rememberSaveable { mutableIntStateOf(0) }

    // 仅外层确实位于栈底时退出 Activity，避免拦截叠加的搜索主壳返回
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val activity = LocalContext.current as? Activity
    BackHandler(enabled = currentRoute == rootRoutePattern && navController.previousBackStackEntry == null) {
        activity?.finish()
    }

    // transition lambda 非组合上下文，须在组合期提前捕获 motionScheme
    val motionScheme = MaterialTheme.motionScheme
    val navigator = androidx.compose.runtime.remember(navController) { AppNavigator(navController) }
    // 插画/小说详情自带封面 sharedBounds hero，走无位移容器淡入微缩，避免与全局侧滑打架
    fun isHeroDetailRoute(route: String?): Boolean = route == ROUTE_ILLUST || route == ROUTE_NOVEL

    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = {
            if (isHeroDetailRoute(targetState.destination.route)) pixivHeroNavEnter(motionScheme) else pixivNavEnter(motionScheme)
        },
        exitTransition = {
            if (isHeroDetailRoute(targetState.destination.route)) pixivHeroNavExit(motionScheme) else pixivNavExit(motionScheme)
        },
        popEnterTransition = {
            if (isHeroDetailRoute(initialState.destination.route)) pixivHeroNavPopEnter(motionScheme) else pixivNavPopEnter(motionScheme)
        },
        popExitTransition = {
            if (isHeroDetailRoute(initialState.destination.route)) pixivHeroNavPopExit(motionScheme) else pixivNavPopExit(motionScheme)
        },
    ) {
        composable(ROUTE_AUTH) {
            AuthRoute(onNetwork = { navigator.openSettings(MeSettingsCategory.NETWORK) })
        }
        composable(ROUTE_ADD_ACCOUNT) {
            AuthRoute(
                onNetwork = { navigator.openSettings(MeSettingsCategory.NETWORK) },
                onClose = navigator::back,
            )
        }
        heroComposable(
            route = MAIN_ROUTE_PATTERN,
            arguments = listOf(nullableStringArg("search"), nullableStringArg("sn")),
            deepLinks = listOf(navDeepLink { uriPattern = "pixiv://tag/{search}" }),
        ) { backStackEntry ->
            val initialSearch = backStackEntry.arguments?.getString("search")
            val initialTagType = if (backStackEntry.arguments?.getString("sn") == "1") TagType.NOVEL else TagType.ILLUST
            MainShell(
                navigator = navigator,
                onLogout = onLogout,
                tourReplayKey = tourReplayKey,
                onboardingComplete = onboardingComplete,
                onCompleteOnboarding = onCompleteOnboarding,
                initialSearch = initialSearch,
                initialSearchTagType = initialTagType,
            )
        }
        heroComposable(
            route = ROUTE_ILLUST,
            arguments = listOf(longArg("illustId")),
            deepLinks = listOf(navDeepLink { uriPattern = "pixiv://illust/{illustId}" }),
        ) {
            IllustDetailTourHost(
                active = !illustDetailTourComplete,
                onFinish = onCompleteIllustDetailTour,
            ) {
                IllustDetailRoute(
                    onBack = navigator::back,
                    onOpenIllust = navigator::openIllust,
                    onOpenViewer = navigator::openViewer,
                    onOpenUser = navigator::openUser,
                    onOpenComments = navigator::openIllustComments,
                    onOpenBookmarkUsers = navigator::openBookmarkUsers,
                    onSearchTag = navigator::searchIllustTag,
                )
            }
        }
        composable(
            route = ROUTE_ILLUST_BOOKMARK_USERS,
            arguments = listOf(longArg("illustId")),
        ) {
            IllustBookmarkUsersRoute(onBack = navigator::back, onOpenUser = navigator::openUser)
        }
        composable(
            route = ROUTE_VIEWER,
            arguments = listOf(
                longArg("illustId"),
                navArgument("page") { type = NavType.IntType; defaultValue = 0 },
            ),
        ) {
            ViewerRoute(onBack = navigator::back)
        }
        composable(
            route = ROUTE_IMAGE_PREVIEW,
            arguments = listOf(nullableStringArg("url"), nullableStringArg("title")),
        ) { backStackEntry ->
            FullscreenImageRoute(
                url = backStackEntry.arguments?.getString("url"),
                title = backStackEntry.arguments?.getString("title").orEmpty(),
                onBack = navigator::back,
            )
        }
        heroComposable(
            route = ROUTE_NOVEL,
            arguments = listOf(longArg("novelId")),
            deepLinks = listOf(navDeepLink { uriPattern = "pixiv://novel/{novelId}" }),
        ) { backStackEntry ->
            val novelId = backStackEntry.arguments?.getLong("novelId") ?: 0L
            NovelDetailTourHost(
                active = !novelDetailTourComplete,
                onFinish = onCompleteNovelDetailTour,
            ) {
                NovelDetailRoute(
                    novelId = novelId,
                    onBack = navigator::back,
                    onOpenNovel = navigator::openNovel,
                    onOpenReader = navigator::openReader,
                    onOpenUser = navigator::openUser,
                    onOpenSeries = navigator::openSeries,
                    onOpenComments = navigator::openNovelComments,
                    onSearchTag = navigator::searchNovelTag,
                )
            }
        }
        composable(
            route = ROUTE_COMMENTS,
            arguments = listOf(
                navArgument("type") { type = NavType.StringType },
                longArg("targetId"),
            ),
        ) {
            CommentListRoute(onBack = navigator::back, onOpenUser = navigator::openUser)
        }
        // 显式方向过渡，覆盖全局默认以适配章节 replace 切换方向
        composable(
            route = ROUTE_READER,
            arguments = listOf(
                longArg("novelId"),
                navArgument("toEnd") { type = NavType.BoolType; defaultValue = false },
            ),
            deepLinks = listOf(navDeepLink { uriPattern = "pixiv://reader/{novelId}" }),
            enterTransition = { slideInHorizontally(tween(220)) { it } + fadeIn(tween(220)) },
            exitTransition = { slideOutHorizontally(tween(220)) { -it } + fadeOut(tween(220)) },
            popEnterTransition = { slideInHorizontally(tween(220)) { -it } + fadeIn(tween(220)) },
            popExitTransition = { slideOutHorizontally(tween(220)) { it } + fadeOut(tween(220)) },
        ) { backStackEntry ->
            val novelId = backStackEntry.arguments?.getLong("novelId") ?: 0L
            val toEnd = backStackEntry.arguments?.getBoolean("toEnd") ?: false
            ReaderRoute(
                novelId = novelId,
                toEnd = toEnd,
                onBack = navigator::back,
                onOpenNovel = { navigator.replaceReader(it, toEnd = false) },
                onOpenNovelToEnd = { navigator.replaceReader(it, toEnd = true) },
                onOpenImage = navigator::openCover,
            )
        }
        heroComposable(
            route = ROUTE_USER,
            arguments = listOf(longArg("userId")),
            deepLinks = listOf(navDeepLink { uriPattern = "pixiv://user/{userId}" }),
        ) { backStackEntry ->
            val userId = backStackEntry.arguments?.getLong("userId") ?: 0L
            UserRoute(
                onBack = navigator::back,
                onOpenIllust = navigator::openIllust,
                onOpenNovel = navigator::openNovel,
                onOpenViewer = navigator::openViewer,
                onOpenCover = navigator::openCover,
                onOpenUser = navigator::openUser,
                onSearchTag = navigator::searchIllustTag,
                onNovelSearchTag = navigator::searchNovelTag,
                onOpenSeries = navigator::openSeries,
                onOpenMangaSeries = navigator::openMangaSeries,
                onOpenUserBookmarks = { navigator.open("user_bookmarks/$userId") },
                onOpenUserFollowing = { navigator.open("user_following/$userId") },
                onOpenDownloads = { navigator.open(ROUTE_DOWNLOADS) },
                novelDetailPane = { selectedId, novelVm, commentVm, onOpenSeries ->
                    NovelDetailPaneSlot(
                        selectedId = selectedId,
                        novelVm = novelVm,
                        commentVm = commentVm,
                        onOpenSeries = onOpenSeries,
                        onOpenReader = navigator::openReader,
                        onOpenUser = navigator::openUser,
                        onSearchTag = navigator::searchNovelTag,
                    )
                },
                seriesDetailPane = { selectedId, onOpenNovel, onOpenSeries ->
                    NovelSeriesPaneSlot(
                        selectedId = selectedId,
                        onOpenNovel = onOpenNovel,
                        onOpenSeries = onOpenSeries,
                        onOpenUser = navigator::openUser,
                        onOpenCover = navigator::openCover,
                        onSearchTag = navigator::searchNovelTag,
                    )
                },
            )
        }
        heroComposable(ROUTE_USER_BOOKMARKS, arguments = listOf(longArg("userId"))) {
            UserBookmarksRoute(
                onBack = navigator::back,
                onOpenIllust = navigator::openIllust,
                onOpenUser = navigator::openUser,
            )
        }
        composable(ROUTE_USER_FOLLOWING, arguments = listOf(longArg("userId"))) {
            UserFollowingRoute(onBack = navigator::back, onOpenUser = navigator::openUser)
        }
        heroComposable(
            route = ROUTE_NOVEL_SERIES,
            arguments = listOf(longArg("seriesId")),
            deepLinks = listOf(navDeepLink { uriPattern = "pixiv://series/{seriesId}" }),
        ) {
            NovelSeriesRoute(
                onBack = navigator::back,
                onOpenNovel = navigator::openNovel,
                onOpenCover = navigator::openCover,
                onOpenUser = navigator::openUser,
                onSearchTag = navigator::searchNovelTag,
                onOpenSeries = navigator::openSeries,
            )
        }
        heroComposable(
            route = ROUTE_MANGA_SERIES,
            arguments = listOf(longArg("seriesId")),
            deepLinks = listOf(navDeepLink { uriPattern = "pixiv://manga_series/{seriesId}" }),
        ) {
            MangaSeriesRoute(
                onBack = navigator::back,
                onOpenIllust = navigator::openIllust,
                onOpenUser = navigator::openUser,
            )
        }
        heroComposable(ROUTE_HISTORY) {
            HistoryRoute(
                onBack = navigator::back,
                onOpenIllust = navigator::openIllust,
                onOpenNovel = navigator::openNovel,
                onOpenUser = navigator::openUser,
                onOpenSeries = navigator::openSeries,
            )
        }
        heroComposable(
            route = "bookmarks?type={type}&tag={tag}",
            arguments = listOf(nullableStringArg("type"), nullableStringArg("tag")),
        ) {
            BookmarkRoute(
                onBack = navigator::back,
                onOpenIllust = navigator::openIllust,
                onOpenNovel = navigator::openNovel,
                onOpenUser = navigator::openUser,
                onOpenSeries = navigator::openSeries,
                onSearchTag = navigator::searchIllustTag,
                onNovelSearchTag = navigator::searchNovelTag,
            )
        }
        composable(
            route = "watchlist?type={type}",
            arguments = listOf(nullableStringArg("type")),
        ) { backStackEntry ->
            WatchlistRoute(
                initialType = WatchlistSegment.parse(backStackEntry.arguments?.getString("type")),
                onBack = navigator::back,
                onOpenSeries = navigator::openSeries,
                onOpenIllust = navigator::openIllust,
            )
        }
        heroComposable(ROUTE_READ_LATER) {
            ReadLaterRoute(
                onBack = navigator::back,
                onOpenIllust = navigator::openIllust,
                onOpenNovel = navigator::openNovel,
                onOpenUser = navigator::openUser,
            )
        }
        composable(ROUTE_NOTIFICATION) {
            NotificationRoute(
                onBack = navigator::back,
                onOpenUser = navigator::openUser,
                onOpenIllust = navigator::openIllust,
                onOpenNovel = navigator::openNovel,
                onOpenGroup = { groupId, title ->
                    navigator.open("notification_group/$groupId?title=${Uri.encode(title.orEmpty())}")
                },
            )
        }
        composable(
            route = ROUTE_NOTIFICATION_GROUP,
            arguments = listOf(longArg("groupId"), nullableStringArg("title")),
        ) {
            NotificationGroupRoute(
                onBack = navigator::back,
                onOpenUser = navigator::openUser,
                onOpenIllust = navigator::openIllust,
                onOpenNovel = navigator::openNovel,
            )
        }
        composable(ROUTE_BLOCKED) {
            BlockedRoute(onBack = navigator::back, onOpenUser = navigator::openUser)
        }
        heroComposable(
            route = ROUTE_DOWNLOADS,
            deepLinks = listOf(navDeepLink { uriPattern = "pixiv://downloads" }),
        ) {
            val context = LocalContext.current
            val retryScope = rememberCoroutineScope()
            DownloadsRoute(
                onBack = navigator::back,
                onOpenIllust = navigator::openIllust,
                onOpenNovel = navigator::openNovel,
                onOpenLocalReader = { entry ->
                    val scope = if (entry.scopeKey.isEmpty()) "" else "?scope=${Uri.encode(entry.scopeKey)}"
                    navigator.open("local_reader/${entry.targetId}/${Uri.encode(entry.format)}$scope")
                },
                onRetry = { entry -> retryScope.launch { retryDownload(context, entry) } },
            )
        }
        composable(
            route = ROUTE_LOCAL_READER,
            arguments = listOf(
                longArg("novelId"),
                navArgument("format") { type = NavType.StringType },
                navArgument("scope") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { backStackEntry ->
            ReaderRoute(
                novelId = backStackEntry.arguments?.getLong("novelId") ?: 0L,
                onBack = navigator::back,
                onOpenNovel = navigator::openReader,
                onOpenImage = navigator::openCover,
            )
        }
        composable(ROUTE_PIXIVISION) { PixivisionRoute(onBack = navigator::back) }
        composable(
            route = ROUTE_REVERSE_SEARCH,
            arguments = listOf(nullableStringArg("uri")),
            deepLinks = listOf(navDeepLink { uriPattern = "pixiv://reverse_search?uri={uri}" }),
        ) {
            ReverseSearchRoute(
                onBack = navigator::back,
                onOpenIllust = navigator::openIllust,
                onOpenUser = navigator::openUser,
            )
        }
        composable(ROUTE_USER_RANKING) {
            UserRankingRoute(onBack = navigator::back, onOpenUser = navigator::openUser)
        }
        illustRankingComposable(ROUTE_AI_RANKING, navigator) { onBack, onIllust, onUser, onViewer, onTag ->
            AiRankingRoute(onBack, onIllust, onUser, onViewer, onTag)
        }
        illustRankingComposable(ROUTE_ERA_RANKING, navigator) { onBack, onIllust, onUser, onViewer, onTag ->
            EraRankingRoute(onBack, onIllust, onUser, onViewer, onTag)
        }
        illustRankingComposable(ROUTE_WALLPAPER_RANKING, navigator) { onBack, onIllust, onUser, onViewer, onTag ->
            WallpaperRankingRoute(onBack, onIllust, onUser, onViewer, onTag)
        }
        illustRankingComposable(ROUTE_MANGA_RANKING, navigator) { onBack, onIllust, onUser, onViewer, onTag ->
            MangaRankingRoute(onBack, onIllust, onUser, onViewer, onTag)
        }
        illustRankingComposable(ROUTE_ILLUST_RANKING, navigator) { onBack, onIllust, onUser, onViewer, onTag ->
            IllustRankingRoute(onBack, onIllust, onUser, onViewer, onTag)
        }
        heroComposable(ROUTE_NOVEL_RANKING) {
            NovelRankingRoute(
                onBack = navigator::back,
                onOpenNovel = navigator::openNovel,
                onOpenUser = navigator::openUser,
                onSearchTag = navigator::searchNovelTag,
                onOpenSeries = navigator::openSeries,
                onOpenReader = navigator::openReader,
            )
        }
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
                    navController.navigate("comic_reader/$episodeId") {
                        popUpTo(ROUTE_COMIC_READER) { inclusive = true }
                    }
                },
            )
        }
        composable(ROUTE_COMIC_SEARCH) {
            ComicSearchRoute(onBack = navigator::back, onOpenWork = navigator::openComicWork)
        }
        composable(
            route = ROUTE_SETTINGS,
            arguments = listOf(navArgument("category") { type = NavType.StringType }),
        ) { backStackEntry ->
            val settingsContext = LocalContext.current
            MeSettingsRoute(
                category = MeSettingsCategory.parse(backStackEntry.arguments?.getString("category")),
                onBack = navigator::back,
                onReplayTour = {
                    onResetDetailTours()
                    tourReplayKey++
                    navigator.back()
                },
                onApplyWallpaperNow = { AutoWallpaperScheduler.runNow(settingsContext) },
                onOpenBlocked = { navigator.open(ROUTE_BLOCKED) },
            )
        }
    }

    LaunchedEffect(navController, activeUid, pendingDeepLink) {
        // 引导完成/登录/登出时替换整栈；已登录的内容页保留当前栈
        val route = navController.currentDestination?.route
        val replaceRoot = when (rootRoute) {
            ROUTE_MAIN -> route == ROUTE_AUTH || previousUid != activeUid
            else -> route != rootRoute
        }
        previousUid = activeUid
        if (replaceRoot) {
            navController.navigate(rootRoute) {
                popUpTo(navController.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }

        // 内容深链等会话就绪后再交由 Navigation 处理
        if (rootRoute == ROUTE_MAIN && pendingDeepLink != null) {
            val host = pendingDeepLink.data?.host
            when (host) {
                "discover" -> navController.navigate("main?search=") { launchSingleTop = true }
                "illust_ranking" -> navController.navigate(ROUTE_ILLUST_RANKING) { launchSingleTop = true }
                "bookmarks" -> navController.navigate(ROUTE_BOOKMARKS) { launchSingleTop = true }
                "read_later" -> navController.navigate(ROUTE_READ_LATER) { launchSingleTop = true }
                else -> {
                    // 已在下载管理页时直接消费，避免点击通知重复叠栈
                    val alreadyAtDownloads = host == "downloads" &&
                        navController.currentDestination?.route == ROUTE_DOWNLOADS
                    if (!alreadyAtDownloads) {
                        navController.handleDeepLink(pendingDeepLink)
                    }
                }
            }
            onDeepLinkHandled(pendingDeepLink)
        }
    }
}

internal class AppNavigator(val nav: NavHostController) {
    fun back() = nav.safeBack()
    fun open(route: String) = nav.navigate(route)
    fun openIllust(id: Long) = open("illust/$id")
    fun openNovel(id: Long) = open("novel/$id")
    fun openUser(id: Long) = open("user/$id")
    fun openSeries(id: Long) = open("novel_series/$id")
    fun openMangaSeries(id: Long) = open("illust_series/$id")
    fun openViewer(id: Long, page: Int) = open("viewer/$id?page=$page")
    fun openReader(id: Long) = open("reader/$id")
    fun openIllustComments(id: Long) = open("comments/illust/$id")
    fun openNovelComments(id: Long) = open("comments/novel/$id")
    fun openBookmarkUsers(id: Long) = open("illust_bookmark_users/$id")
    fun openWatchlist(segment: WatchlistSegment) = open("watchlist?type=${segment.routeValue}")
    fun openCover(url: String) = open("image_preview?url=${Uri.encode(url)}")
    fun openImage(url: String, title: String) = open("image_preview?url=${Uri.encode(url)}&title=${Uri.encode(title)}")
    fun openFanboxWeb(url: String, title: String) = open("fanbox_web?url=${Uri.encode(url)}&title=${Uri.encode(title)}")
    fun openComicWork(workId: Long) = open("comic_work/$workId")
    fun openReverseSearch(uri: String? = null) {
        val route = if (uri.isNullOrBlank()) "reverse_search" else "reverse_search?uri=${Uri.encode(uri)}"
        open(route)
    }
    fun openSettings(category: MeSettingsCategory) = open("settings/${category.routeValue}")
    fun searchIllustTag(tag: String) = nav.navigateTagSearch(tag, TagType.ILLUST)
    fun searchNovelTag(tag: String) = nav.navigateTagSearch(tag, TagType.NOVEL)

    // 章节切换用 popUpTo(inclusive=true) 替换栈，使返回键直接退出阅读器
    fun replaceReader(id: Long, toEnd: Boolean) {
        val suffix = if (toEnd) "?toEnd=true" else ""
        nav.navigate("reader/$id$suffix") { popUpTo(ROUTE_READER) { inclusive = true } }
    }
}

private fun longArg(name: String): NamedNavArgument = navArgument(name) { type = NavType.LongType }

private fun nullableStringArg(name: String): NamedNavArgument = navArgument(name) {
    type = NavType.StringType
    nullable = true
    defaultValue = null
}

private fun NavGraphBuilder.heroComposable(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    deepLinks: List<NavDeepLink> = emptyList(),
    content: @Composable (NavBackStackEntry) -> Unit,
) {
    composable(route = route, arguments = arguments, deepLinks = deepLinks) { entry ->
        CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
            content(entry)
        }
    }
}

private fun NavGraphBuilder.illustRankingComposable(
    route: String,
    navigator: AppNavigator,
    content: @Composable (
        onBack: () -> Unit,
        onOpenIllust: (Long) -> Unit,
        onOpenUser: (Long) -> Unit,
        onOpenViewer: (Long, Int) -> Unit,
        onSearchTag: (String) -> Unit,
    ) -> Unit,
) {
    heroComposable(route) {
        content(
            navigator::back,
            navigator::openIllust,
            navigator::openUser,
            navigator::openViewer,
            navigator::searchIllustTag,
        )
    }
}

/**
 * 栈底静默忽略，防 pop 过渡中穿透连点再次触发 navigateUp 弹出 startDestination 导致空栈竞态；
 * 外部深链单页栈则显式回到 main。
 */
private fun NavHostController.safeBack() {
    if (previousBackStackEntry != null) {
        navigateUp()
    } else if (
        currentDestination?.route in setOf(
            ROUTE_ILLUST,
            ROUTE_NOVEL,
            ROUTE_READER,
            ROUTE_USER,
            ROUTE_DOWNLOADS,
            ROUTE_NOVEL_SERIES,
            ROUTE_MANGA_SERIES,
        )
    ) {
        navigate(ROUTE_MAIN) {
            popUpTo(graph.id) { inclusive = true }
            launchSingleTop = true
        }
    } else {
        Log.d("PixivNavGraph", "safeBack: 栈底忽略（穿透/误触/越界返回），避免空栈")
    }
}

/** 压栈新 main 搜索会话而非清栈：popUpTo(main) 会弹掉排行/详情来源页导致返回链断裂。 */
private fun NavHostController.navigateTagSearch(tag: String, tagType: TagType = TagType.ILLUST) {
    val sn = if (tagType == TagType.NOVEL) "&sn=1" else ""
    navigate("main?search=${Uri.encode(tag)}$sn") {
        launchSingleTop = true
    }
}
