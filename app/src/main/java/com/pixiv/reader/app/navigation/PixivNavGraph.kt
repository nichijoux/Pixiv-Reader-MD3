package com.pixiv.reader.app.navigation

import androidx.activity.compose.LocalActivity
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDeepLink
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.pixiv.reader.app.wallpaper.AutoWallpaperScheduler
import com.pixiv.reader.core.common.model.TagType
import com.pixiv.reader.core.ui.component.detail.LocalNavAnimatedVisibilityScope
import com.pixiv.reader.core.ui.component.image.ZoomableImage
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
import com.pixiv.reader.feature.manga.IllustRankingRoute
import com.pixiv.reader.feature.manga.MangaRankingRoute
import com.pixiv.reader.feature.manga.MangaSeriesRoute
import com.pixiv.reader.feature.notification.NotificationRoute
import com.pixiv.reader.feature.novel.ui.NovelDetailRoute
import com.pixiv.reader.feature.novel.ui.NovelRankingRoute
import com.pixiv.reader.feature.novel.ui.NovelSeriesRoute
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.shared.resources.Res
import com.pixiv.reader.shared.resources.appearance_setup_save_failed
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupDraft
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupMode
import com.pixiv.reader.feature.onboarding.ui.AndroidAppearance
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupScreen
import com.pixiv.reader.feature.onboarding.ui.DisclaimerMode
import com.pixiv.reader.feature.onboarding.ui.DisclaimerScreen
import com.pixiv.reader.feature.onboarding.ui.IllustDetailTourHost
import com.pixiv.reader.feature.onboarding.ui.NovelDetailTourHost
import com.pixiv.reader.feature.reader.ui.ReaderRoute
import com.pixiv.reader.feature.user.ui.BlockedRoute
import com.pixiv.reader.feature.user.ui.DownloadsRoute
import com.pixiv.reader.feature.user.ui.HistoryRoute
import com.pixiv.reader.feature.user.ui.LocalIllustRoute
import com.pixiv.reader.feature.user.ui.MeSettingsCategory
import com.pixiv.reader.feature.user.ui.MeSettingsRoute
import com.pixiv.reader.feature.user.ui.ReadLaterRoute
import com.pixiv.reader.feature.user.ui.UserBookmarksRoute
import com.pixiv.reader.feature.user.ui.UserFollowingRoute
import com.pixiv.reader.feature.user.ui.UserRoute
import com.pixiv.reader.feature.viewer.ViewerRoute
import com.pixiv.reader.feature.watchlist.WatchlistRoute
import com.pixiv.reader.feature.watchlist.WatchlistSegment

const val ROUTE_AUTH = "auth"
const val ROUTE_ADD_ACCOUNT = "add_account"
const val ROUTE_MAIN = "main"

// search 为跨 Tab 搜索词，sn=1 表示小说标签
private const val MAIN_ROUTE_PATTERN = "main?search={search}&sn={sn}"

const val ROUTE_COMMENTS = "comments/{type}/{targetId}"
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
const val ROUTE_FANBOX_HOME = "fanbox_home"
const val ROUTE_FANBOX_POST = "fanbox_post/{postId}"
const val ROUTE_FANBOX_WEB = "fanbox_web?url={url}&title={title}"
const val ROUTE_COMIC_HOME = "comic_home"
const val ROUTE_COMIC_WORK = "comic_work/{workId}"
const val ROUTE_COMIC_READER = "comic_reader/{episodeId}"
const val ROUTE_COMIC_SEARCH = "comic_search"
const val ROUTE_SETTINGS = "settings/{category}"
const val ROUTE_DISCLAIMER = "disclaimer"
const val ROUTE_APPEARANCE_SETUP = "appearance_setup"

internal fun shouldResetNavigation(
    previousUid: Long,
    activeUid: Long,
    route: String?,
    previousRoute: String?,
    settingsCategory: String?,
    newSession: Boolean = false,
): Boolean {
    if (activeUid > 0L) return newSession || previousUid != activeUid || route == ROUTE_AUTH
    if (route == ROUTE_AUTH) return false
    // 未登录时只恢复从登录页打开的网络设置，登出后不能沿用旧账号的返回栈。
    val loginNetwork = previousUid == activeUid && route == ROUTE_SETTINGS &&
        previousRoute == ROUTE_AUTH && settingsCategory == MeSettingsCategory.NETWORK.routeValue
    return !loginNetwork
}

/**
 * 应用根导航：除 main 外全部全屏隐藏底栏；内层 Tab 须经 MainShell 回调上抛至顶层路由。
 * 深链 scheme 为 `pixiv://`（illust/novel/reader/user/downloads）；OAuth 回调 `pixiv://account/login` 由 MainActivity 拦截。
 */
@Composable
fun PixivNavGraph(
    activeUid: Long,
    generation: Long,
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
    appearanceDraft: AppearanceSetupDraft = AppearanceSetupDraft(),
    onApplyAppearanceSetup: suspend (AppearanceSetupDraft) -> Unit = {},
) {
    // startDestination 只在首次装配确定，后续登录态变化通过替换返回栈切换；实景引导在登录进入主壳后展示
    val rootRoute = if (activeUid > 0L) ROUTE_MAIN else ROUTE_AUTH
    var previousUid by rememberSaveable { mutableLongStateOf(activeUid) }
    // 代次仅在当前进程内有意义，恢复已保存的路由时沿用 UID 判断。
    var previousGeneration by remember { mutableLongStateOf(generation) }
    val startDestination = rememberSaveable { rootRoute }
    val rootRoutePattern = if (rootRoute == ROUTE_MAIN) MAIN_ROUTE_PATTERN else rootRoute
    var tourReplayKey by rememberSaveable { mutableIntStateOf(0) }

    // 仅外层确实位于栈底时退出 Activity，避免拦截叠加的搜索主壳返回
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val activity = LocalActivity.current
    BackHandler(enabled = currentRoute == rootRoutePattern && navController.previousBackStackEntry == null) {
        activity?.finish()
    }

    // transition lambda 非组合上下文，须在组合期提前捕获 motionScheme
    val motionScheme = MaterialTheme.motionScheme
    val navigator = androidx.compose.runtime.remember(navController) { AppNavigator(navController) }
    val settingsContext = LocalContext.current
    fun replayTour() {
        onResetDetailTours()
        tourReplayKey++
    }
    fun applyWallpaperNow() {
        AutoWallpaperScheduler.runNow(settingsContext, activeUid, generation)
    }
    val loggedIn by rememberUpdatedState(activeUid > 0L)
    val homeContentWidth = remember { mutableStateOf<Pair<Configuration, Int>?>(null) }
    // 插画/小说详情自带封面 sharedBounds hero，走无位移容器淡入微缩，避免与全局侧滑打架
    fun isHeroDetailRoute(destination: NavDestination) =
        destination.hasRoute<IllustDestination>() || destination.hasRoute<NovelDestination>()

    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = {
            if (isHeroDetailRoute(targetState.destination)) pixivHeroNavEnter(motionScheme) else pixivNavEnter(motionScheme)
        },
        exitTransition = {
            if (isHeroDetailRoute(targetState.destination)) pixivHeroNavExit(motionScheme) else pixivNavExit(motionScheme)
        },
        popEnterTransition = {
            if (isHeroDetailRoute(initialState.destination)) pixivHeroNavPopEnter(motionScheme) else pixivNavPopEnter(motionScheme)
        },
        popExitTransition = {
            if (isHeroDetailRoute(initialState.destination)) pixivHeroNavPopExit(motionScheme) else pixivNavPopExit(motionScheme)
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
            val initialSearch = if (backStackEntry.arguments?.getString("sn") == "discover") ""
                else backStackEntry.arguments?.getString("search")
            val initialTagType = if (backStackEntry.arguments?.getString("sn") == "1") TagType.NOVEL else TagType.ILLUST
            val config = LocalConfiguration.current
            MainShell(
                navigator = navigator,
                onLogout = onLogout,
                onReplayTour = ::replayTour,
                onApplyWallpaperNow = ::applyWallpaperNow,
                tourReplayKey = tourReplayKey,
                onboardingComplete = onboardingComplete,
                onCompleteOnboarding = onCompleteOnboarding,
                initialSearch = initialSearch,
                initialSearchTagType = initialTagType,
                onContentWidthChanged = { homeContentWidth.value = Configuration(config) to it },
            )
        }
        heroComposable<IllustDestination>(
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
        composable<BookmarkUsersDestination> {
            IllustBookmarkUsersRoute(onBack = navigator::back, onOpenUser = navigator::openUser)
        }
        composable<ViewerDestination> {
            ViewerRoute(onBack = navigator::back)
        }
        composable<LocalIllustDestination> {
            LocalIllustRoute(onBack = navigator::back, onOpenIllust = navigator::openIllust)
        }
        composable<LocalIllustPageDestination> {
            LocalIllustRoute(onBack = navigator::back, onOpenIllust = navigator::openIllust)
        }
        composable(
            route = ROUTE_IMAGE_PREVIEW,
            arguments = listOf(nullableStringArg("url"), nullableStringArg("title")),
        ) { backStackEntry ->
            FullscreenImageRoute(
                url = backStackEntry.arguments?.getString("url"),
                title = backStackEntry.arguments?.getString("title").orEmpty(),
                onBack = navigator::back,
            ) { url, title, modifier ->
                ZoomableImage(model = url, contentDescription = title, modifier = modifier)
            }
        }
        heroComposable<NovelDestination>(
            deepLinks = listOf(navDeepLink { uriPattern = "pixiv://novel/{novelId}" }),
        ) { backStackEntry ->
            val novelId = backStackEntry.toRoute<NovelDestination>().novelId
            NovelDetailTourHost(
                active = !novelDetailTourComplete,
                onFinish = onCompleteNovelDetailTour,
            ) {
                NovelDetailRoute(
                    novelId = novelId,
                    onBack = navigator::back,
                    onOpenNovel = navigator::openNovel,
                    onOpenReader = navigator::openReaderFromNovel,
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
        composable<ReaderDestination>(
            deepLinks = listOf(navDeepLink { uriPattern = "pixiv://reader/{novelId}" }),
            enterTransition = { slideInHorizontally(tween(220)) { it } + fadeIn(tween(220)) },
            exitTransition = { slideOutHorizontally(tween(220)) { -it } + fadeOut(tween(220)) },
            popEnterTransition = { slideInHorizontally(tween(220)) { -it } + fadeIn(tween(220)) },
            popExitTransition = { slideOutHorizontally(tween(220)) { it } + fadeOut(tween(220)) },
        ) { backStackEntry ->
            val (novelId, toEnd) = backStackEntry.toRoute<ReaderDestination>()
            ReaderRoute(
                novelId = novelId,
                toEnd = toEnd,
                onBack = navigator::back,
                onOpenNovel = { navigator.replaceReader(it, toEnd = false) },
                onOpenNovelDetail = navigator::openNovelFromReader,
                onOpenNovelToEnd = { navigator.replaceReader(it, toEnd = true) },
                onOpenImage = navigator::openCover,
            )
        }
        heroComposable<UserDestination>(
            deepLinks = listOf(navDeepLink { uriPattern = "pixiv://user/{userId}" }),
        ) { backStackEntry ->
            val userId = backStackEntry.toRoute<UserDestination>().userId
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
                onOpenUserBookmarks = { navController.navigate(UserBookmarksDestination(userId)) },
                onOpenUserFollowing = { navController.navigate(UserFollowingDestination(userId)) },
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
        heroComposable<UserBookmarksDestination> {
            UserBookmarksRoute(
                onBack = navigator::back,
                onOpenIllust = navigator::openIllust,
                onOpenUser = navigator::openUser,
            )
        }
        composable<UserFollowingDestination> {
            UserFollowingRoute(onBack = navigator::back, onOpenUser = navigator::openUser)
        }
        heroComposable<NovelSeriesDestination>(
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
        heroComposable<MangaSeriesDestination>(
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
                detailPane = { WorkDetailPaneSlot(it, navigator) },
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
                detailPane = { WorkDetailPaneSlot(it, navigator) },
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
                detailPane = { WorkDetailPaneSlot(it, navigator) },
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
            NotificationRoute(
                onBack = navigator::back,
                onOpenUser = navigator::openUser,
                onOpenIllust = navigator::openIllust,
                onOpenNovel = navigator::openNovel,
            )
        }
        composable(ROUTE_BLOCKED) {
            BlockedRoute(
                onBack = navigator::back,
                onOpenUser = navigator::openUser,
                onOpenIllust = navigator::openIllust,
                onOpenNovel = navigator::openNovel,
            )
        }
        heroComposable(
            route = ROUTE_DOWNLOADS,
            deepLinks = listOf(navDeepLink { uriPattern = "pixiv://downloads" }),
        ) {
            DownloadsRoute(
                onBack = navigator::back,
                onOpenIllust = navigator::openIllust,
                onOpenLocalIllust = { entry ->
                    if (entry.scopeKey.isEmpty()) navController.navigate(LocalIllustDestination(entry.targetId))
                    else navController.navigate(LocalIllustPageDestination(entry.targetId, entry.scopeKey))
                },
                onOpenNovel = navigator::openNovel,
                onOpenLocalReader = { entry ->
                    navController.navigate(LocalReaderDestination(entry.targetId, entry.format, entry.scopeKey))
                },
            )
        }
        composable<LocalReaderDestination> { backStackEntry ->
            ReaderRoute(
                novelId = backStackEntry.toRoute<LocalReaderDestination>().novelId,
                onBack = navigator::back,
                onOpenNovel = {},
                onOpenNovelDetail = navigator::openNovelFromReader,
                onOpenImage = navigator::openCover,
            )
        }
        composable<LocalDocumentDestination> {
            ReaderRoute(
                onBack = navigator::back,
                onOpenNovel = {},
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
        fanboxGraph(navigator)
        comicGraph(navigator)
        composable(
            route = ROUTE_SETTINGS,
            arguments = listOf(navArgument("category") { type = NavType.StringType }),
        ) { backStackEntry ->
            // 登录/添加账号页只允许调网络，不显示通往其他设置的侧栏。
            val fromMain = rememberSaveable {
                navController.previousBackStackEntry?.destination?.route == MAIN_ROUTE_PATTERN
            }
            MeSettingsRoute(
                category = MeSettingsCategory.parse(backStackEntry.arguments?.getString("category")),
                allowCategorySwitch = loggedIn && fromMain,
                onBack = navigator::back,
                onReplayTour = {
                    replayTour()
                    navigator.back()
                },
                onApplyWallpaperNow = ::applyWallpaperNow,
                onOpenBlocked = { navigator.open(ROUTE_BLOCKED) },
                onOpenDisclaimer = { navigator.open(ROUTE_DISCLAIMER) },
                onOpenAppearanceSetup = { navigator.open(ROUTE_APPEARANCE_SETUP) },
            )
        }
        composable(ROUTE_DISCLAIMER) {
            DisclaimerScreen(
                mode = DisclaimerMode.READ_ONLY,
                onBack = navigator::back,
            )
        }
        composable(ROUTE_APPEARANCE_SETUP) {
            val scope = rememberCoroutineScope()
            val activity = LocalActivity.current
            var saving by remember { mutableStateOf(false) }
            var errorMessageRes by remember { mutableStateOf<UiStringId?>(null) }
            val config = LocalConfiguration.current
            AppearanceSetupScreen(
                host = AndroidAppearance,
                mode = AppearanceSetupMode.SETTINGS,
                homeContentWidthPx = homeContentWidth.value?.takeIf { it.first == config }?.second ?: 0,
                initialDraft = appearanceDraft,
                saving = saving,
                errorMessageRes = errorMessageRes,
                onBack = navigator::back,
                onApply = { draft ->
                    if (saving) return@AppearanceSetupScreen
                    val languageChanged = draft.appLanguage != appearanceDraft.appLanguage
                    saving = true
                    errorMessageRes = null
                    scope.launch {
                        try {
                            onApplyAppearanceSetup(draft)
                            saving = false
                            navigator.back()
                            if (languageChanged) activity?.recreate()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            saving = false
                            errorMessageRes = Res.string.appearance_setup_save_failed
                        }
                    }
                },
            )
        }
    }

    LaunchedEffect(navController, activeUid, generation, pendingDeepLink) {
        // 引导完成/登录/登出时替换整栈；已登录的内容页保留当前栈
        val entry = navController.currentBackStackEntry
        val replaceRoot = shouldResetNavigation(
            previousUid = previousUid,
            activeUid = activeUid,
            route = entry?.destination?.route,
            previousRoute = navController.previousBackStackEntry?.destination?.route,
            settingsCategory = entry?.arguments?.getString("category"),
            newSession = previousGeneration != generation,
        )
        previousUid = activeUid
        previousGeneration = generation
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
                "discover" -> navController.navigate("main?sn=discover")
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

internal fun longArg(name: String): NamedNavArgument = navArgument(name) { type = NavType.LongType }

internal fun nullableStringArg(name: String): NamedNavArgument = navArgument(name) {
    type = NavType.StringType
    nullable = true
    defaultValue = null
}

private inline fun <reified T : Any> NavGraphBuilder.heroComposable(
    deepLinks: List<NavDeepLink> = emptyList(),
    noinline content: @Composable (NavBackStackEntry) -> Unit,
) {
    composable<T>(deepLinks = deepLinks) { entry ->
        CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
            content(entry)
        }
    }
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
