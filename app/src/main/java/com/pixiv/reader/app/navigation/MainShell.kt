package com.pixiv.reader.app.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import com.pixiv.reader.core.common.model.TagType
import com.pixiv.reader.core.common.parse.BackStep
import com.pixiv.reader.core.common.parse.backStep
import com.pixiv.reader.core.common.ui.useRail
import com.pixiv.reader.core.ui.component.detail.LocalHeroMorphEnabled
import com.pixiv.reader.core.ui.component.detail.SEARCH_BAR_HERO_KEY
import com.pixiv.reader.core.ui.component.detail.searchBarHeroBounds
import com.pixiv.reader.core.ui.component.feedback.LocalAppTourRevealState
import com.pixiv.reader.core.ui.component.layout.AdaptiveNavScaffold
import com.pixiv.reader.core.ui.component.layout.DiscoverOverlay
import com.pixiv.reader.core.ui.component.layout.KeepAliveTabContainer
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.component.layout.rememberMainNavigationItems
import com.pixiv.reader.feature.discover.ui.DiscoverRoute
import com.pixiv.reader.feature.follow.ui.FollowRoute
import com.pixiv.reader.feature.home.HomeRoute
import com.pixiv.reader.feature.manga.MangaRoute
import com.pixiv.reader.feature.novel.ui.NovelRoute
import com.pixiv.reader.feature.onboarding.ui.AppTourHost
import com.pixiv.reader.feature.user.ui.MeRoute
import com.pixiv.reader.feature.watchlist.WatchlistSegment

/**
 * 随 MainShell 所在的顶层 backStackEntry 存活：隔离 5 个常驻 Tab 各自的 ViewModelStore
 * （防止平板详情 pane 的 IllustViewModel / NovelViewModel / CommentListViewModel 跨 Tab 串用），
 * 旋转不丢失状态，MainShell 离栈时统一清空。
 */
internal class MainShellTabStoreViewModel : ViewModel() {
    private val stores = mutableMapOf<String, ViewModelStore>()

    fun storeFor(route: String): ViewModelStore = stores.getOrPut(route) { ViewModelStore() }

    override fun onCleared() {
        stores.values.forEach { it.clear() }
        stores.clear()
    }
}

/**
 * 单个常驻 Tab 的独立宿主（ViewModelStore + SavedStateRegistry + 受控 Lifecycle）。
 * 非激活态将 Lifecycle 降到 CREATED：自动暂停隐藏页的 collectAsStateWithLifecycle 与 BackHandler，
 * 同时保留整棵 Compose 树与滚动状态，切回毫秒级恢复零重建。
 */
private class TabScopeOwner(
    override val viewModelStore: ViewModelStore,
    private val parentFactoryOwner: HasDefaultViewModelProviderFactory,
) : ViewModelStoreOwner,
    HasDefaultViewModelProviderFactory,
    SavedStateRegistryOwner,
    LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)

    init {
        savedStateController.performAttach()
        enableSavedStateHandles()
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    override val lifecycle: Lifecycle get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory
        get() = parentFactoryOwner.defaultViewModelProviderFactory

    override val defaultViewModelCreationExtras: CreationExtras
        get() = MutableCreationExtras(parentFactoryOwner.defaultViewModelCreationExtras).apply {
            set(SAVED_STATE_REGISTRY_OWNER_KEY, this@TabScopeOwner)
            set(VIEW_MODEL_STORE_OWNER_KEY, this@TabScopeOwner)
        }

    fun moveTo(state: Lifecycle.State) {
        if (lifecycleRegistry.currentState != state &&
            lifecycleRegistry.currentState != Lifecycle.State.DESTROYED
        ) {
            lifecycleRegistry.currentState = state
        }
    }
}

/** 登录后主壳：跨 Tab 搜索经 pendingSearch 单次消费，深链进入时以 discover_tab 为单条目栈。 */
@Composable
internal fun MainShell(
    navigator: AppNavigator,
    onLogout: () -> Unit,
    onReplayTour: () -> Unit,
    onApplyWallpaperNow: () -> Unit,
    tourReplayKey: Int = 0,
    onboardingComplete: Boolean = true,
    onCompleteOnboarding: () -> Unit = {},
    initialSearch: String? = null,
    initialSearchTagType: TagType? = null,
    onContentWidthChanged: (Int) -> Unit = {},
) {
    val tabs = rememberMainNavigationItems()
    val useRail = currentWindowSizeClass().useRail()
    val hasInitialSearch = initialSearch != null
    var activeTab by rememberSaveable { mutableStateOf("home_tab") }
    var discoverOpen by rememberSaveable { mutableStateOf(hasInitialSearch) }
    // 仅从首页搜索栏进入搜索时激活 hero 共享边界，退场空闲后自动复位为零开销
    var searchHeroEnabled by rememberSaveable { mutableStateOf(false) }
    var replayingTour by rememberSaveable { mutableStateOf(false) }
    var lastTourReplayKey by rememberSaveable { mutableIntStateOf(tourReplayKey) }
    val showAppTour = !hasInitialSearch && !discoverOpen && (!onboardingComplete || replayingTour)
    val discoverVisibility = remember { MutableTransitionState(discoverOpen) }
    discoverVisibility.targetState = discoverOpen
    LaunchedEffect(discoverVisibility.isIdle, discoverVisibility.currentState) {
        if (discoverVisibility.isIdle && !discoverVisibility.currentState) {
            searchHeroEnabled = false
        }
    }
    // 5 个主 Tab 按首次访问懒加载后常驻保活，切 Tab 零销毁零重建（旋转后自动补入当前 activeTab）
    val visitedTabs = remember {
        mutableStateListOf<String>().apply {
            if (!discoverOpen) add(activeTab)
        }
    }
    LaunchedEffect(activeTab, discoverOpen) {
        if (!discoverOpen && activeTab !in visitedTabs) {
            visitedTabs.add(activeTab)
        }
    }
    var searchSequence by rememberSaveable { mutableIntStateOf(0) }
    var activeSearch by rememberSaveable(initialSearch, initialSearchTagType) {
        mutableStateOf(initialSearch?.takeIf(String::isNotBlank))
    }
    var activeTagType by rememberSaveable(initialSearch, initialSearchTagType) {
        mutableStateOf(initialSearchTagType ?: TagType.ILLUST)
    }
    LaunchedEffect(tourReplayKey) {
        if (tourReplayKey != lastTourReplayKey) {
            lastTourReplayKey = tourReplayKey
            searchHeroEnabled = false
            activeTab = "home_tab"
            discoverOpen = false
            activeSearch = null
            if ("home_tab" !in visitedTabs) visitedTabs.add("home_tab")
            replayingTour = true
        }
    }

    // 重复点击当前 Tab 递增计数触发滚回顶部；页面侧仅响应变化，防首次进入误滚
    val tabReselectKeys = remember { mutableStateMapOf<String, Int>() }

    fun navigateToTab(route: String) {
        if (route == "discover_tab") {
            searchHeroEnabled = !discoverOpen && activeTab == "home_tab"
            discoverOpen = true
            return
        }
        if (!discoverOpen && activeTab == route) {
            tabReselectKeys[route] = (tabReselectKeys[route] ?: 0) + 1
            return
        }
        if (discoverOpen && (route != "home_tab" || activeTab != "home_tab")) {
            searchHeroEnabled = false
        }
        if (route !in visitedTabs) {
            visitedTabs.add(route)
        }
        activeTab = route
        discoverOpen = false
        activeSearch = null
    }

    fun launchTagSearch(tag: String, tagType: TagType = TagType.ILLUST) {
        searchHeroEnabled = false
        searchSequence++
        activeSearch = tag
        activeTagType = tagType
        discoverOpen = true
    }

    // 搜索层打开时优先收起搜索（深链会话直接离开本 main 实例）；非首页主 Tab 返回先回首页
    BackHandler(enabled = discoverOpen || activeTab != "home_tab") {
        when (backStep(
            canPop = discoverOpen && navigator.nav.previousBackStackEntry != null,
            search = discoverOpen, searchFromPage = hasInitialSearch, home = activeTab != "home_tab",
        )) {
            BackStep.POP -> navigator.back()
            BackStep.CLOSE_SEARCH -> {
                discoverOpen = false
                activeSearch = null
                if (activeTab !in visitedTabs) visitedTabs.add(activeTab)
            }
            BackStep.HOME -> navigateToTab("home_tab")
            else -> Unit
        }
    }

    val tabOrder = remember(tabs) {
        tabs.mapIndexed { index, item -> item.route to index }.toMap()
    }
    val tabStoreVm: MainShellTabStoreViewModel = viewModel()

    AppTourHost(
        active = showAppTour,
        onRequireTab = { tabRoute ->
            if (discoverOpen || activeTab != tabRoute) {
                navigateToTab(tabRoute)
            }
        },
        onFinish = {
            if (!onboardingComplete || replayingTour) onCompleteOnboarding()
            replayingTour = false
            if (!discoverOpen && activeTab != "home_tab") {
                navigateToTab("home_tab")
            }
        },
    ) {
    AdaptiveNavScaffold(
        items = tabs,
        selectedRoute = if (discoverOpen) "discover_tab" else activeTab,
        onSelect = { route -> navigateToTab(route) },
        // 手机端发现页隐藏底栏；平板端侧栏常驻，避免搜索栏 hero 过渡期侧栏收缩导致内容区横移漂移
        showBottomBar = useRail || !discoverOpen,
        keepBottomBarVisible = showAppTour,
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .onSizeChanged { onContentWidthChanged(it.width) },
        ) {
            KeepAliveTabContainer(
                visitedTabs = visitedTabs,
                activeTab = activeTab,
                tabOrder = tabOrder,
                tabHost = { route, current, content ->
                    TabScopedHost(route, current && !discoverOpen, tabStoreVm, content)
                },
                modifier = Modifier.fillMaxSize(),
            ) { route ->
                when (route) {
                    "home_tab" -> HomeRoute(
                        reselectKey = tabReselectKeys["home_tab"] ?: 0,
                        tourActive = showAppTour,
                        searchBarVisible = !(discoverOpen && searchHeroEnabled),
                        searchBarHeroEnabled = searchHeroEnabled && activeTab == "home_tab",
                        onOpenSearch = { navigateToTab("discover_tab") },
                        onSearchTag = { launchTagSearch(it) },
                        onOpenIllust = navigator::openIllust,
                        onOpenUser = navigator::openUser,
                        onOpenNotifications = { navigator.open(ROUTE_NOTIFICATION) },
                        onOpenViewer = navigator::openViewer,
                    )

                    "manga_tab" -> MangaRoute(
                        reselectKey = tabReselectKeys["manga_tab"] ?: 0,
                        onSearchTag = { launchTagSearch(it) },
                        onOpenIllust = navigator::openIllust,
                        onOpenMangaRanking = { navigator.open(ROUTE_MANGA_RANKING) },
                        onOpenIllustRanking = { navigator.open(ROUTE_ILLUST_RANKING) },
                        onOpenWatchlist = { navigator.openWatchlist(WatchlistSegment.MANGA) },
                        onOpenUser = navigator::openUser,
                        onOpenViewer = navigator::openViewer,
                    )

                    "novel_tab" -> NovelRoute(
                        reselectKey = tabReselectKeys["novel_tab"] ?: 0,
                        onOpenNovel = navigator::openNovel,
                        onOpenUser = navigator::openUser,
                        onOpenNovelRanking = { navigator.open(ROUTE_NOVEL_RANKING) },
                        onOpenSeries = navigator::openSeries,
                        onSearchTag = { launchTagSearch(it, TagType.NOVEL) },
                        onOpenReader = navigator::openReader,
                        onResumeLocal = { id, key -> navigator.nav.navigate(LocalReaderDestination.resume(id, key)) },
                        onOpenDocument = { uri -> navigator.nav.navigate(LocalDocumentDestination(uri)) },
                        onOpenCover = navigator::openCover,
                    )

                    "follow_tab" -> FollowRoute(
                        reselectKey = tabReselectKeys["follow_tab"] ?: 0,
                        onOpenIllust = navigator::openIllust,
                        onOpenNovel = navigator::openNovel,
                        onOpenUser = navigator::openUser,
                        onOpenSeries = navigator::openSeries,
                        onOpenViewer = navigator::openViewer,
                        onSearchTag = { launchTagSearch(it, TagType.NOVEL) },
                        // feature 间禁止互依，小说与系列 pane 由 app 层槽位注入
                        novelDetailPane = { selectedId, novelVm, commentVm, onOpenSeries ->
                            NovelDetailPaneSlot(
                                selectedId = selectedId,
                                novelVm = novelVm,
                                commentVm = commentVm,
                                onOpenSeries = onOpenSeries,
                                onOpenReader = navigator::openReader,
                                onOpenUser = navigator::openUser,
                                onSearchTag = { launchTagSearch(it, TagType.NOVEL) },
                            )
                        },
                        seriesDetailPane = { selectedId, onOpenNovel, onOpenSeries ->
                            NovelSeriesPaneSlot(
                                selectedId = selectedId,
                                onOpenNovel = onOpenNovel,
                                onOpenSeries = onOpenSeries,
                                onOpenUser = navigator::openUser,
                                onOpenCover = navigator::openCover,
                                onSearchTag = { launchTagSearch(it, TagType.NOVEL) },
                            )
                        },
                    )

                    "me_tab" -> MeRoute(
                        onAddAccount = { navigator.open(ROUTE_ADD_ACCOUNT) },
                        reselectKey = tabReselectKeys["me_tab"] ?: 0,
                        onLogout = onLogout,
                        onOpenHistory = { navigator.open(ROUTE_HISTORY) },
                        onOpenBookmarks = { navigator.open(ROUTE_BOOKMARKS) },
                        onOpenWatchlist = { navigator.openWatchlist(WatchlistSegment.NOVEL) },
                        onOpenReadLater = { navigator.open(ROUTE_READ_LATER) },
                        onOpenPixivision = { navigator.open(ROUTE_PIXIVISION) },
                        onOpenBlocked = { navigator.open(ROUTE_BLOCKED) },
                        onOpenDownloads = { navigator.open(ROUTE_DOWNLOADS) },
                        onOpenUser = navigator::openUser,
                        onOpenFanbox = { navigator.open(ROUTE_FANBOX_HOME) },
                        onOpenFanboxWeb = navigator::openFanboxWeb,
                        onOpenComic = { navigator.open(ROUTE_COMIC_HOME) },
                        onOpenSettings = navigator::openSettings,
                        onReplayTour = onReplayTour,
                        onApplyWallpaperNow = onApplyWallpaperNow,
                        onOpenDisclaimer = { navigator.open(ROUTE_DISCLAIMER) },
                        onOpenAppearanceSetup = { navigator.open(ROUTE_APPEARANCE_SETUP) },
                    )
                }
            }

            DiscoverOverlay(discoverVisibility, searchHeroEnabled) {
                TabScopedHost(
                    route = "discover_tab",
                    isActive = discoverOpen,
                    tabStoreVm = tabStoreVm,
                ) {
                    DiscoverRoute(
                        detailPane = { target, searchTag -> WorkDetailPaneSlot(target, navigator, searchTag) },
                        onOpenIllust = navigator::openIllust,
                        onOpenNovel = navigator::openNovel,
                        onOpenUser = navigator::openUser,
                        onOpenSeries = navigator::openSeries,
                        onOpenMangaSeries = navigator::openMangaSeries,
                        onOpenPixivision = { navigator.open(ROUTE_PIXIVISION) },
                        onOpenUserRanking = { navigator.open(ROUTE_USER_RANKING) },
                        onOpenAiRanking = { navigator.open(ROUTE_AI_RANKING) },
                        onOpenEraRanking = { navigator.open(ROUTE_ERA_RANKING) },
                        onOpenWallpaperRanking = { navigator.open(ROUTE_WALLPAPER_RANKING) },
                        onOpenReverseSearch = { navigator.openReverseSearch() },
                        initialQuery = activeSearch,
                        initialTagType = activeTagType.takeIf { activeSearch != null },
                        initialSearchSequence = searchSequence,
                        modifier = Modifier.searchBarHeroBounds(
                            key = SEARCH_BAR_HERO_KEY,
                            animatedVisibilityScope = this@DiscoverOverlay,
                            enabled = searchHeroEnabled,
                        ),
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun TabScopedHost(
    route: String,
    isActive: Boolean,
    tabStoreVm: MainShellTabStoreViewModel,
    content: @Composable () -> Unit,
) {
    val parentVmOwner = checkNotNull(LocalViewModelStoreOwner.current)
    val parentFactoryOwner = parentVmOwner as HasDefaultViewModelProviderFactory
    val parentLifecycle = LocalLifecycleOwner.current.lifecycle
    val owner = remember(route, tabStoreVm, parentFactoryOwner) {
        TabScopeOwner(
            viewModelStore = tabStoreVm.storeFor(route),
            parentFactoryOwner = parentFactoryOwner,
        )
    }

    fun syncState() {
        val parentState = parentLifecycle.currentState
        if (parentState == Lifecycle.State.DESTROYED) {
            owner.moveTo(Lifecycle.State.DESTROYED)
            return
        }
        val target = if (isActive) {
            parentState
        } else {
            minOf(parentState, Lifecycle.State.CREATED)
        }
        if (target.isAtLeast(Lifecycle.State.CREATED)) {
            owner.moveTo(target)
        }
    }

    DisposableEffect(owner, parentLifecycle, isActive) {
        syncState()
        val observer = LifecycleEventObserver { _, _ -> syncState() }
        parentLifecycle.addObserver(observer)
        onDispose {
            parentLifecycle.removeObserver(observer)
        }
    }
    DisposableEffect(owner) {
        onDispose {
            owner.moveTo(Lifecycle.State.DESTROYED)
        }
    }

    // 隐藏 Tab / 被搜索层盖住的底层 Tab 禁挂 hero sharedBounds 与引导目标，防止跨页重键或残留坐标
    val heroMorphEnabled = LocalHeroMorphEnabled.current && isActive
    val tourRevealState = if (isActive) LocalAppTourRevealState.current else null
    CompositionLocalProvider(
        LocalViewModelStoreOwner provides owner,
        LocalLifecycleOwner provides owner,
        LocalSavedStateRegistryOwner provides owner,
        LocalHeroMorphEnabled provides heroMorphEnabled,
        LocalAppTourRevealState provides tourRevealState,
        content = content,
    )
}
