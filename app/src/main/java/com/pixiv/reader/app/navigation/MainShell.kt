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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.MainTab
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.design.MainNavigation
import com.pixiv.reader.shared.design.ReaderShell
import com.pixiv.reader.shared.feed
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
import com.pixiv.reader.core.ui.component.detail.LocalHeroMorphEnabled
import com.pixiv.reader.core.ui.component.detail.SEARCH_BAR_HERO_KEY
import com.pixiv.reader.core.ui.component.detail.searchBarHeroBounds
import com.pixiv.reader.core.ui.component.feedback.LocalAppTourRevealState
import com.pixiv.reader.core.ui.component.layout.DiscoverOverlay
import com.pixiv.reader.core.ui.component.layout.KeepAliveTabContainer
import com.pixiv.reader.feature.discover.ui.DiscoverRoute
import com.pixiv.reader.feature.follow.ui.FollowRoute
import com.pixiv.reader.feature.home.HomeRoute
import com.pixiv.reader.feature.manga.MangaRoute
import com.pixiv.reader.feature.novel.ui.NovelRoute
import com.pixiv.reader.feature.user.ui.MeRoute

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

private val mainNavigationSaver = listSaver<MainNavigation, Any>(
    save = {
        listOf(it.tab.route, it.discovery?.feed?.name.orEmpty(), it.discovery?.text.orEmpty(), it.searchSequence)
    },
    restore = { values ->
        val feed = Feed.entries.firstOrNull { it.name == values[1] }
        MainNavigation(
            initial = MainTab.from(values[0] as String),
            search = feed?.let { Query(it, text = values[2] as String) },
            sequence = values[3] as Int,
        )
    },
)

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
    val navigation = rememberSaveable(initialSearch, initialSearchTagType, saver = mainNavigationSaver) {
        MainNavigation(search = initialSearch?.let {
            Query((initialSearchTagType ?: TagType.ILLUST).search.feed, text = it)
        })
    }
    val activeTab = navigation.tab.route
    val discoverOpen = navigation.searching
    val activeSearch = navigation.discovery?.text?.takeIf(String::isNotBlank)
    val activeTagType = if (navigation.discovery?.feed == Feed.SEARCH_NOVELS) TagType.NOVEL else TagType.ILLUST
    // 仅从首页搜索栏进入搜索时激活 hero 共享边界，退场空闲后自动复位为零开销
    var searchHeroEnabled by rememberSaveable { mutableStateOf(false) }
    var replayingTour by rememberSaveable { mutableStateOf(false) }
    var lastTourReplayKey by rememberSaveable { mutableIntStateOf(tourReplayKey) }
    val showAppTour = initialSearch == null && !discoverOpen && (!onboardingComplete || replayingTour)
    val discoverVisibility = remember { MutableTransitionState(discoverOpen) }
    discoverVisibility.targetState = discoverOpen
    LaunchedEffect(discoverVisibility.isIdle, discoverVisibility.currentState) {
        if (discoverVisibility.isIdle && !discoverVisibility.currentState) {
            searchHeroEnabled = false
        }
    }
    LaunchedEffect(tourReplayKey) {
        if (tourReplayKey != lastTourReplayKey) {
            lastTourReplayKey = tourReplayKey
            searchHeroEnabled = false
            navigation.switchTo(MainTab.HOME)
            replayingTour = true
        }
    }

    fun launchTagSearch(tag: String, type: TagType = TagType.ILLUST) {
        searchHeroEnabled = false
        navigation.search(tag, type)
    }

    val novelSearch: (String) -> Unit = { launchTagSearch(it, TagType.NOVEL) }
    BackHandler(enabled = discoverOpen || navigation.tab != MainTab.HOME) {
        val step = navigation.back(
            canPop = discoverOpen && navigator.nav.previousBackStackEntry != null,
            fromPage = initialSearch != null,
        )
        if (step == BackStep.POP) navigator.back()
    }

    val tabOrder = remember { MainTab.entries.associate { it.route to it.ordinal } }
    val tabStoreVm: MainShellTabStoreViewModel = viewModel()
    ReaderShell(
        navigation = navigation,
        showTour = showAppTour,
        onFinishTour = {
            if (!onboardingComplete || replayingTour) onCompleteOnboarding()
            replayingTour = false
            if (!navigation.searching) navigation.switchTo(MainTab.HOME)
        },
        onLeaveSearch = { if (it != MainTab.HOME) searchHeroEnabled = false },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .onSizeChanged { onContentWidthChanged(it.width) },
        ) {
            KeepAliveTabContainer(
                visitedTabs = navigation.visitedTabs,
                activeTab = activeTab,
                tabOrder = tabOrder,
                tabHost = { route, current, content ->
                    TabScopedHost(route, current && !discoverOpen, tabStoreVm, content)
                },
                modifier = Modifier.fillMaxSize(),
            ) { route ->
                val tab = MainTab.from(route)
                val reselect = navigation.reselectKey(tab)
                when (tab) {
                    MainTab.HOME -> HomeRoute(
                        pages = navigator,
                        reselectKey = reselect,
                        tourActive = showAppTour,
                        searchBarVisible = !(discoverOpen && searchHeroEnabled),
                        searchBarHeroEnabled = searchHeroEnabled && navigation.tab == MainTab.HOME,
                        onOpenSearch = {
                            searchHeroEnabled = !navigation.searching && navigation.tab == MainTab.HOME
                            navigation.search()
                        },
                        onSearchTag = { launchTagSearch(it) },
                        onOpenViewer = navigator::openViewer,
                    )

                    MainTab.MANGA -> MangaRoute(
                        pages = navigator,
                        reselectKey = reselect,
                        onSearchTag = { launchTagSearch(it) },
                        onOpenViewer = navigator::openViewer,
                    )

                    MainTab.NOVEL -> NovelRoute(
                        pages = navigator,
                        reselectKey = reselect,
                        onSearchTag = novelSearch,
                        onResumeLocal = { id, key -> navigator.nav.navigate(LocalReaderDestination.resume(id, key)) },
                        onOpenDocument = { uri -> navigator.nav.navigate(LocalDocumentDestination(uri)) },
                        onOpenCover = navigator::openCover,
                    )

                    MainTab.FOLLOW -> FollowRoute(
                        pages = navigator,
                        reselectKey = reselect,
                        onOpenViewer = navigator::openViewer,
                        onSearchTag = novelSearch,
                        // feature 间禁止互依，小说与系列 pane 由 app 层槽位注入
                        novelDetailPane = { id, novel, comments, series ->
                            navigator.NovelDetailPaneSlot(id, novel, comments, series, novelSearch)
                        },
                        seriesDetailPane = { id, novel, series ->
                            navigator.NovelSeriesPaneSlot(id, novel, series, novelSearch)
                        },
                    )

                    MainTab.ME -> MeRoute(
                        pages = navigator,
                        reselectKey = reselect,
                        onLogout = onLogout,
                        onOpenFanboxWeb = navigator::openFanboxWeb,
                        onReplayTour = onReplayTour,
                        onApplyWallpaperNow = onApplyWallpaperNow,
                        onOpenAppearanceSetup = { navigator.open(ROUTE_APPEARANCE_SETUP) },
                    )
                }
            }

            DiscoverOverlay(discoverVisibility, searchHeroEnabled) {
                TabScopedHost(
                    route = MainTab.DISCOVER,
                    isActive = discoverOpen,
                    tabStoreVm = tabStoreVm,
                ) {
                    DiscoverRoute(
                        pages = navigator,
                        detailPane = { target, searchTag -> WorkDetailPaneSlot(target, navigator, searchTag) },
                        initialQuery = activeSearch,
                        initialTagType = activeTagType.takeIf { activeSearch != null },
                        initialSearchSequence = navigation.searchSequence,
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
