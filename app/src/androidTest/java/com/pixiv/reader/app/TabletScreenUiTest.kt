package com.pixiv.reader.app

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.Tag
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.ugoira.UgoiraState
import com.pixiv.reader.core.ui.R as UiR
import com.pixiv.reader.core.ui.component.detail.IllustDetailContent
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.input.LocalVolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.input.VolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.input.VolumeKeyPaging
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.AdaptiveNavScaffold
import com.pixiv.reader.core.ui.component.layout.KeepAliveTabContainer
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.mainNavigationItems
import com.pixiv.reader.core.ui.component.list.FilteredAutoLoadMoreEffect
import com.pixiv.reader.core.ui.component.text.CaptionTranslation
import com.pixiv.reader.core.ui.component.text.LocalTextTranslator
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.feature.auth.AuthUiState
import com.pixiv.reader.feature.auth.LoginScreen
import com.pixiv.reader.feature.auth.R as AuthR
import com.pixiv.reader.feature.bookmark.BookmarkPages
import com.pixiv.reader.feature.bookmark.BookmarkRestrict
import com.pixiv.reader.feature.bookmark.BookmarkType
import com.pixiv.reader.feature.home.HomeFeedChips
import com.pixiv.reader.feature.home.HomeSearchBar
import com.pixiv.reader.feature.home.HomeTopBar
import com.pixiv.reader.feature.onboarding.R as OnboardingR
import com.pixiv.reader.feature.onboarding.ui.AndroidAppearance
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupDraft
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupMode
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupScreen
import com.pixiv.reader.feature.onboarding.ui.DisclaimerMode
import com.pixiv.reader.feature.onboarding.ui.DisclaimerScreen
import com.pixiv.reader.feature.user.ui.MeContent
import com.pixiv.reader.feature.user.ui.MeSettingsCategory
import com.pixiv.reader.feature.user.ui.SettingsPage
import com.pixiv.reader.feature.viewer.R as ViewerR
import com.pixiv.reader.feature.viewer.ViewerPages
import com.pixiv.reader.feature.viewer.ViewerPosition
import com.pixiv.reader.feature.viewer.rememberViewerPosition
import com.pixiv.reader.shared.design.localizedString
import com.pixiv.reader.shared.resources.Res
import com.pixiv.reader.shared.resources.update_downloading_progress
import com.pixiv.reader.shared.resources.viewer_gif_export_title
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow

/** 使用真实平板组件和本地资源，固定逻辑尺寸并排除系统状态栏。不会读取或写入用户账号。 */
class TabletScreenUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun screen(dark: Boolean = false, content: @Composable () -> Unit) {
        val configuration = Configuration(compose.activity.resources.configuration).apply {
            setLocale(Locale.SIMPLIFIED_CHINESE)
            screenWidthDp = TabletSceneData.WIDTH
            screenHeightDp = TabletSceneData.HEIGHT
            orientation = Configuration.ORIENTATION_LANDSCAPE
        }
        val context = compose.activity.createConfigurationContext(configuration)
        compose.setContent {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val scale = minOf(1f, constraints.maxWidth / TabletSceneData.WIDTH.toFloat(),
                    constraints.maxHeight / TabletSceneData.HEIGHT.toFloat())
                CompositionLocalProvider(
                    LocalConfiguration provides configuration,
                    LocalContext provides context,
                    LocalResources provides context.resources,
                    LocalDensity provides Density(scale),
                ) {
                    PixivReaderTheme(darkTheme = dark, dynamicColor = false) {
                        Surface(Modifier.size(TabletSceneData.WIDTH.dp, TabletSceneData.HEIGHT.dp)
                            .consumeWindowInsets(WindowInsets.systemBars)
                            .testTag("tablet")) { content() }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("tabletScreens") != "true") return
        val bitmap = compose.onNodeWithTag("tablet").captureToImage().asAndroidBitmap()
        File(compose.activity.cacheDir, "$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        val root = compose.onRoot(useUnmergedTree = true).fetchSemanticsNode()
        compose.runOnIdle { writeTabletMetrics(File(compose.activity.cacheDir, "$name.tsv"), root) }
    }

    @Test fun nestedLanguagesStayLocalAndPreserveFormattedValues() {
        val initialLocale = Locale.getDefault()
        val contexts = listOf("zh-CN", "zh-TW", "en", "ja").associateWith { tag ->
            val configuration = Configuration(compose.activity.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(tag))
            }
            compose.activity.createConfigurationContext(configuration)
        }
        screen {
            Column {
                contexts.forEach { (tag, context) ->
                    CompositionLocalProvider(
                        LocalContext provides context,
                        LocalResources provides context.resources,
                        LocalConfiguration provides context.resources.configuration,
                    ) {
                        val action = localizedString(Res.string.viewer_gif_export_title)
                        val progress = localizedString(Res.string.update_downloading_progress, "1 KB", "4 KB", 25)
                        Text("$tag · $action · $progress")
                    }
                }
            }
        }
        for ((tag, context) in contexts) {
            val action = context.getString(ViewerR.string.viewer_gif_export_title)
            val progress = context.getString(UiR.string.update_downloading_progress, "1 KB", "4 KB", 25)
            compose.onNodeWithText("$tag · $action · $progress").assertIsDisplayed()
        }
        assertEquals(initialLocale, Locale.getDefault())
    }

    @Test fun navigationKeepsTheSelectedTabAndCorrectInsetsAcrossPhoneAndTabletWidths() {
        val items = mainNavigationItems("首页", "作品", "小说", "关注", "我的")
        var width by mutableIntStateOf(390)
        var style by mutableStateOf(BottomNavBarStyle.DOCKED)
        var showBar by mutableStateOf(true)
        var selected by mutableStateOf("home_tab")
        var bottom = 0.dp
        screen {
            val configuration = Configuration(LocalConfiguration.current).apply {
                screenWidthDp = width
                screenHeightDp = 720
                orientation = if (width < 720) Configuration.ORIENTATION_PORTRAIT else Configuration.ORIENTATION_LANDSCAPE
            }
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                Box(Modifier.wrapContentSize().size(width.dp, 720.dp)) {
                    AdaptiveNavScaffold(items, selected, { selected = it }, showBottomBar = showBar, navBarStyle = style) {
                        val padding = LocalNavBarBottomPadding.current
                        SideEffect { bottom = padding }
                        Text(selected)
                    }
                }
            }
        }

        fun verifyTabs(horizontal: Boolean, expectedPadding: Int, label: String) {
            compose.waitForIdle()
            val first = compose.onNodeWithText("首页").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val last = compose.onNodeWithText("我的").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            if (horizontal) assertTrue(first.right <= last.left) else assertTrue(first.bottom <= last.top)
            compose.onNodeWithText(label).assertIsSelected()
            compose.runOnIdle { assertEquals(expectedPadding.dp, bottom) }
        }

        verifyTabs(true, 64, "首页")
        compose.onNodeWithText("小说").performClick()
        compose.onNodeWithText("novel_tab").assertIsDisplayed()
        compose.runOnIdle {
            width = 599
            style = BottomNavBarStyle.FLOATING_CAPSULE
        }
        verifyTabs(true, 76, "小说")
        compose.runOnIdle { width = 600 }
        verifyTabs(false, 0, "小说")
        compose.onNodeWithText("关注").performClick()
        compose.onNodeWithText("follow_tab").assertIsDisplayed()
        compose.runOnIdle { width = 840 }
        verifyTabs(false, 0, "关注")
        compose.runOnIdle { width = 390 }
        verifyTabs(true, 76, "关注")
        compose.runOnIdle { showBar = false }
        compose.onNodeWithText("关注").assertDoesNotExist()
        compose.onNodeWithText("follow_tab").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0.dp, bottom) }
    }

    @Test fun profileStartsSplitAndKeepsTheSelectedPaneWhenResized() {
        var width by mutableIntStateOf(1280)
        var opened: MeSettingsCategory? = null
        var dirty by mutableStateOf(false)
        screen {
            val configuration = Configuration(LocalConfiguration.current).apply { screenWidthDp = width }
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                Box(Modifier.wrapContentSize().size(width.dp, 780.dp)) {
                    AdaptiveNavScaffold(
                        mainNavigationItems("首页", "作品", "小说", "关注", "我的"), "me_tab", {},
                    ) {
                        MeContent(
                            reselectKey = 0,
                            onOpenHistory = {}, onOpenBookmarks = {}, onOpenWatchlist = {}, onOpenReadLater = {},
                            onOpenPixivision = {}, onOpenBlocked = {}, onOpenDownloads = {}, onOpenFanbox = {},
                            onOpenComic = {}, onOpenTalk = {}, onLogout = {}, account = { Text("Sora") },
                            onOpenSettings = { opened = it },
                            settingsSummary = { it.routeValue },
                            settingsPane = { category, close ->
                                SettingsPage(
                                    activeCategory = category, allowCategorySwitch = false, onSelect = {},
                                    hasUnsavedDraft = dirty, onDiscardDrafts = { dirty = false },
                                    onBack = close, embedded = true,
                                ) { current, _ -> Text("detail · ${current.routeValue}") }
                            },
                        )
                    }
                }
            }
        }

        fun verifySplit(left: String, right: String) {
            val tab = compose.onNodeWithText(left).assertIsDisplayed().assertIsSelected().fetchSemanticsNode()
            val detail = compose.onNodeWithText(right).assertIsDisplayed().fetchSemanticsNode()
            assertTrue(tab.boundsInRoot.right <= detail.boundsInRoot.left)
            compose.runOnIdle { assertEquals(null, opened) }
        }

        verifySplit("账号与内容", "我的收藏")
        compose.onNodeWithText("外观与显示").performClick()
        verifySplit("外观与显示", "detail · appearance")
        compose.runOnIdle { width = 600 }
        compose.onNodeWithText("网络").performClick()
        verifySplit("网络", "detail · network")
        compose.runOnIdle { width = 390 }
        compose.onNodeWithText("账号与内容").assertDoesNotExist()
        compose.onNodeWithText("detail · network").assertIsDisplayed()
        compose.runOnIdle {
            width = 840
            dirty = true
        }
        verifySplit("网络", "detail · network")
        compose.onNodeWithText("账号与内容").performClick()
        compose.onNodeWithText("放弃修改").performClick()
        verifySplit("账号与内容", "我的收藏")
        compose.runOnIdle { width = 599 }
        compose.onNodeWithText("账号与内容").assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("外观与显示"))
        compose.onNodeWithText("外观与显示").performClick()
        compose.runOnIdle {
            assertFalse(dirty)
            assertEquals(MeSettingsCategory.APPEARANCE, opened)
        }
    }

    @Test fun tabRetainsStateAndOnlyTheVisiblePageHandlesVolumeKeys() {
        val dispatcher = VolumeKeyDispatcher()
        val active = mutableStateOf("home")
        val order = mapOf("home" to 0, "novels" to 1)
        screen {
            CompositionLocalProvider(LocalVolumeKeyDispatcher provides dispatcher) {
                KeepAliveTabContainer(
                    visitedTabs = order.keys.toList(),
                    activeTab = active.value,
                    tabOrder = order,
                    tabHost = { _, _, content -> content() },
                ) { route ->
                    var position by remember { mutableIntStateOf(0) }
                    VolumeKeyPaging(active.value == route) { forward -> position += if (forward) 1 else -1 }
                    Text("$route · $position")
                }
            }
        }
        compose.runOnIdle { assertTrue(dispatcher.dispatch(forward = true)) }
        compose.onNodeWithText("home · 1").assertIsDisplayed()
        compose.runOnIdle { active.value = "novels" }
        compose.runOnIdle { assertTrue(dispatcher.dispatch(forward = false)) }
        compose.onNodeWithText("novels · -1").assertIsDisplayed()
        compose.runOnIdle { active.value = "home" }
        compose.onNodeWithText("home · 1").assertIsDisplayed()
    }

    @Test fun viewerRestoresDeferredPageAndUsesTheCenterOfTheStrip() {
        var count by mutableIntStateOf(0)
        var orientation by mutableStateOf(ViewerOrientation.HORIZONTAL)
        lateinit var position: ViewerPosition
        lateinit var strip: LazyListState
        screen {
            val current = rememberViewerPosition("fixture", initialPage = 3, pageCount = count, orientation = orientation)
            SideEffect { position = current }
            if (count != 0) {
                ViewerPages(current, zoomed = false, strip = { state ->
                    SideEffect { strip = state }
                    LazyColumn(Modifier.fillMaxSize(), state = state) {
                        items(count) { index -> Box(Modifier.fillParentMaxSize().testTag("strip-$index")) }
                    }
                }) { page, _ ->
                    Box(Modifier.fillMaxSize().testTag("image-$page"))
                }
            }
        }
        compose.runOnIdle {
            assertEquals(null, position.settledPage)
            assertFalse(position.step(1))
            count = 6
        }
        compose.runOnIdle {
            assertEquals(3, position.settledPage)
            orientation = ViewerOrientation.VERTICAL
        }
        compose.onNodeWithTag("image-3").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(3, position.currentPage)
            orientation = ViewerOrientation.SEAMLESS
        }
        compose.onNodeWithTag("strip-3").assertIsDisplayed()
        compose.runOnIdle {
            val viewport = strip.layoutInfo.viewportSize.height
            strip.requestScrollToItem(3, viewport * 3 / 4)
        }
        compose.runOnIdle {
            assertEquals(3, strip.firstVisibleItemIndex)
            assertEquals(4, position.settledPage)
            orientation = ViewerOrientation.HORIZONTAL
        }
        compose.onNodeWithTag("image-4").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(4, position.currentPage)
            assertFalse(position.jump(6))
            assertTrue(position.step(1))
        }
        compose.waitUntil(5_000) { position.settledPage == 5 }
        compose.runOnIdle {
            assertFalse(position.step(1))
            count = 2
        }
        compose.onNodeWithTag("image-1").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, position.settledPage) }
    }

    @Test fun bookmarkSelectionLocksThePagerUntilExit() {
        var type by mutableStateOf(BookmarkType.ILLUST)
        var selecting by mutableStateOf(false)
        screen {
            Column(Modifier.fillMaxSize()) {
                BookmarkPages(
                    type = type,
                    onSelectType = { type = it },
                    selecting = selecting,
                    restrict = BookmarkRestrict.PUBLIC,
                    onSelectRestrict = {},
                    tags = emptyList(),
                    selectedTag = null,
                    onSelectTag = {},
                    selectionBar = { Text("多选中") },
                ) { page, current ->
                    Box(Modifier.fillMaxSize().testTag("page-${page.name}")) {
                        if (current) Text("active-${page.name}")
                    }
                }
            }
        }
        compose.onNodeWithText("active-ILLUST").assertIsDisplayed()
        compose.onNodeWithText("小说").performClick()
        compose.onNodeWithText("active-NOVEL").assertIsDisplayed()
        compose.runOnIdle { selecting = true }
        compose.onNodeWithText("多选中").assertIsDisplayed()
        compose.onNodeWithTag("page-NOVEL").performTouchInput { swipeRight() }
        compose.runOnIdle {
            assertEquals(BookmarkType.NOVEL, type)
            selecting = false
        }
        compose.onNodeWithTag("page-NOVEL").performTouchInput { swipeRight() }
        compose.onNodeWithText("active-ILLUST").assertIsDisplayed()
        compose.runOnIdle { assertEquals(BookmarkType.ILLUST, type) }
    }

    @Test fun filteredFeedStopsAfterThreePagesAndResetsWhenTheFilterChanges() {
        val filter = mutableStateOf("one")
        val count = mutableIntStateOf(1)
        screen {
            FilteredAutoLoadMoreEffect(
                filterKey = filter.value, rawCount = count.intValue, visibleCount = 0,
                hasMore = true, isLoadingMore = false, error = null,
                onLoadMore = { count.intValue++ },
            )
        }
        compose.runOnIdle {
            assertEquals(4, count.intValue)
            filter.value = "two"
        }
        compose.runOnIdle { assertEquals(7, count.intValue) }
    }

    @Test fun disclaimer() {
        screen { DisclaimerScreen(DisclaimerMode.REQUIRED) }
        compose.onNodeWithText("免责声明与使用须知").assertIsDisplayed()
        capture("disclaimer")
    }

    @Test fun login() {
        var networkOpened = false
        screen {
            LoginScreen(
                onNetwork = { networkOpened = true }, onClose = null, savedAccounts = emptyList(),
                onSwitch = {}, onToken = {}, uiState = AuthUiState.Idle, onLogin = {}, onRegister = {}, onDismissError = {},
            )
        }
        compose.onNodeWithText("登录 Pixiv").assertIsDisplayed()
        capture("login")
        compose.onNodeWithText("网络设置").performClick()
        compose.runOnIdle { assertTrue(networkOpened) }
    }

    @Test fun loginPreservesAccountActionsAndBlocksResubmission() {
        var state by mutableStateOf<AuthUiState>(AuthUiState.Error(UiMessage(AuthR.string.auth_error_network)))
        val events = mutableListOf<String>()
        screen {
            LoginScreen(
                onNetwork = {}, onClose = null, savedAccounts = listOf(User(7L, "Alice")),
                onSwitch = { events += "switch:$it" },
                onToken = { events += "token" },
                uiState = state,
                onLogin = { events += "login"; state = AuthUiState.Loading },
                onRegister = { events += "register" },
                onDismissError = { state = AuthUiState.Idle },
            )
        }
        compose.onNodeWithText("网络错误，请检查网络").assertIsDisplayed()
        compose.onNodeWithText("知道了").performClick()
        compose.onNodeWithText("网络错误，请检查网络").assertDoesNotExist()
        compose.onNodeWithText("以 Alice（7）登录").performClick()
        compose.onNodeWithText("注册临时账号").performClick()
        compose.onNodeWithText("使用 Refresh Token 登录").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("登录 Pixiv").performClick()
        for (label in listOf("网络设置", "注册临时账号", "以 Alice（7）登录", "使用 Refresh Token 登录")) {
            compose.onNodeWithText(label).assertIsNotEnabled()
        }
        compose.runOnIdle { assertEquals(listOf("switch:7", "register", "login"), events) }
    }

    @Test fun appearance() {
        screen {
            AppearanceSetupScreen(AppearanceSetupMode.STARTUP, AndroidAppearance, AppearanceSetupDraft(appLanguage = "zh", dynamicColor = false), {})
        }
        compose.onNodeWithText("选择界面语言").assertIsDisplayed()
        capture("setup-language")
        compose.onNodeWithText("English").performClick()
        compose.onNodeWithText("Choose app language").assertIsDisplayed()
        capture("setup-english")
        compose.onNodeWithText("简体中文").performClick()
        compose.onNodeWithText("下一步").performClick()
        compose.onNodeWithText("主题模式").assertIsDisplayed()
        capture("setup-theme")
    }

    @Test fun homeFiltersAndTrendingTagsStayAlignedWhenSwitchingFeeds() {
        var page by mutableIntStateOf(0)
        var query = ""
        screen {
            Box(Modifier.wrapContentSize().width(390.dp)) {
                HomeFeedChips(page, { page = it }, TabletSceneData.topics, { it }, { it }, { query = it })
            }
        }

        fun centerY(label: String) = compose.onNodeWithText(label, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center.y

        assertEquals(centerY("蓝色"), centerY("为你推荐"), 1f)
        compose.onNodeWithText("关注").performClick().assertIsSelected()
        assertEquals(centerY("蓝色"), centerY("关注"), 1f)
        compose.onNodeWithText("蓝色").performClick()
        compose.runOnIdle { assertEquals("蓝色", query) }
    }

    @Test fun lightHome() = home(false)
    @Test fun darkHome() = home(true)

    private fun home(dark: Boolean) {
        val data = TabletSceneData
        val works = data.entries.map { entry ->
            val cover = if (entry.night) OnboardingR.drawable.preview_illust_starlight else OnboardingR.drawable.preview_illust_dawn
            val url = "android.resource://${compose.activity.packageName}/$cover"
            Illust(
                id = entry.id, title = entry.title, type = "illust",
                user = User(data.AUTHOR_ID, data.AUTHOR),
                tags = data.tags.map { Tag(it) }, image_urls = ImageUrls(medium = url, large = url),
                width = data.ART_WIDTH, height = entry.height, page_count = entry.pages,
                is_bookmarked = false, caption = data.CAPTION,
            )
        }
        val translation = CaptionTranslation(
            settings = MutableStateFlow(TranslationSettings()), language = { "zh" },
            translate = { _, _ -> error("样例不发起翻译请求") }, openBrowser = { _, _ -> error("样例不打开浏览器") },
        )
        var selected by mutableLongStateOf(0L)
        var route = ""
        screen(dark) {
            val items = mainNavigationItems(
                stringResource(R.string.main_tab_home), stringResource(R.string.main_tab_manga),
                stringResource(R.string.main_tab_novel), stringResource(R.string.main_tab_follow),
                stringResource(R.string.main_tab_me),
            )
            AdaptiveNavScaffold(items, "home_tab", { route = it }) {
                Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = { HomeTopBar(0, {}) { HomeSearchBar({}, Modifier.fillMaxWidth()) } },
                ) { padding ->
                    ListDetailOverlay(
                        selected = selected.takeIf { it > 0 },
                        onClose = { selected = 0L },
                        modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                        listContent = { width, _ ->
                            AdaptiveContentBox(maxWidth = width) {
                                Column(Modifier.fillMaxSize()) {
                                    HomeFeedChips(0, {}, data.topics, { it }, { it }, {})
                                    IllustWaterfallGrid(works, { selected = it }, {}, false, false,
                                        onToggleFavorite = { _, _ -> }, onTagClick = {}, pinchToToggleCompactCard = true)
                                }
                            }
                        },
                    ) {
                        val current = works.first()
                        val pages = works.take(2).map {
                            IllustPageInfo(it.image_urls?.large, it.image_urls?.large, it.width, it.height)
                        }
                        CompositionLocalProvider(LocalTextTranslator provides translation) {
                            IllustDetailContent(
                                illust = current, pages = pages, ugoiraState = UgoiraState.Idle, relatedItems = works.drop(1),
                                onOpenViewer = {}, onOpenUser = {}, onOpenIllust = {}, onSearchTag = {},
                                isAuthorFollowed = false, isAuthorFollowing = true, onToggleFollowAuthor = {},
                                isBookmarked = false, isBookmarking = false, onToggleBookmark = {},
                                onBookmarkLongClick = {}, onDownload = {}, onOpenComments = {},
                            )
                        }
                    }
                }
            }
        }
        compose.onNodeWithText(data.entries.first().title, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("夏日").assertIsDisplayed()
        capture(if (dark) "home-dark" else "home")
        compose.onNodeWithText(data.entries.first().title, useUnmergedTree = true).performClick()
        compose.onNodeWithText("全屏").assertIsDisplayed()
        compose.onNodeWithText("翻译").assertIsDisplayed()
        compose.onNodeWithText(data.CAPTION, substring = true, useUnmergedTree = true).assertIsDisplayed()
        capture(if (dark) "detail-dark" else "detail")
        compose.onNodeWithText("小说").performClick()
        compose.runOnIdle {
            assertEquals(1L, selected)
            assertEquals("novel_tab", route)
        }
    }
}
