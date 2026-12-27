package com.pixiv.reader.app

import androidx.compose.ui.res.stringResource
import com.pixiv.reader.core.ui.component.rememberApplicationIcon
import com.pixiv.reader.feature.auth.LoginSession
import kotlinx.coroutines.awaitCancellation
import com.pixiv.reader.core.ui.component.card.illustCards
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.common.model.PageSnapshot
import com.pixiv.reader.core.network.model.detailWork
import com.pixiv.reader.core.ui.component.detail.DetailControls
import com.pixiv.reader.core.common.format.formatCount
import androidx.compose.ui.semantics.SemanticsProperties
import com.pixiv.reader.core.ui.component.text.CaptionLinks
import com.pixiv.reader.core.ui.component.text.LocalCaptionLinks
import com.pixiv.reader.core.ui.component.detail.ArtworkInfo
import com.pixiv.reader.core.ui.component.detail.defaultIllustDetailStrings
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.Tag
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.download.DownloadTarget
import com.pixiv.reader.core.common.download.novelExports
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.ThemeMode
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.common.model.ComicChapter
import com.pixiv.reader.core.common.model.ComicChapterEntry
import com.pixiv.reader.core.common.model.ComicDetails
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.ui.R as UiR
import com.pixiv.reader.feature.illust.IllustDetailPage
import com.pixiv.reader.core.ui.component.detail.IllustDetailPagingState
import com.pixiv.reader.core.ui.component.detail.rememberIllustDetailPagingState
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.input.LocalVolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.input.VolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.input.VolumeKeyPaging
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.AdaptiveNavScaffold
import com.pixiv.reader.core.ui.component.layout.KeepAliveTabContainer
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.mainNavigationItems
import com.pixiv.reader.core.ui.component.layout.rememberMainNavigationItems
import com.pixiv.reader.core.ui.component.list.FilteredAutoLoadMoreEffect
import com.pixiv.reader.core.ui.component.text.CaptionTranslation
import com.pixiv.reader.core.ui.component.text.LocalTextTranslator
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.feature.auth.LoginForm
import com.pixiv.reader.feature.auth.R as AuthR
import com.pixiv.reader.feature.bookmark.BookmarkPages
import com.pixiv.reader.feature.bookmark.BookmarkRestrict
import com.pixiv.reader.feature.bookmark.BookmarkType
import com.pixiv.reader.feature.comic.state.ComicChaptersPage
import com.pixiv.reader.feature.comic.ui.ComicWorkLayout
import com.pixiv.reader.feature.home.HomeFeedChips
import com.pixiv.reader.feature.home.HomeSearchBar
import com.pixiv.reader.feature.home.HomeTopBar
import com.pixiv.reader.core.network.fanbox.FanboxArticle
import com.pixiv.reader.core.network.fanbox.FanboxCommentPreview
import com.pixiv.reader.core.network.fanbox.FanboxPlanPreview
import com.pixiv.reader.core.network.fanbox.FanboxPostPreview
import com.pixiv.reader.core.network.fanbox.FanboxSection
import com.pixiv.reader.core.network.fanbox.FanboxSource
import com.pixiv.reader.core.network.model.InboxItem
import com.pixiv.reader.feature.fanbox.state.FanboxPostController
import com.pixiv.reader.feature.fanbox.ui.FanboxPostLayout
import com.pixiv.reader.core.network.novel.SeriesContents
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.feature.notification.NotificationPage
import com.pixiv.reader.core.network.novel.SeriesSelection
import com.pixiv.reader.feature.novel.ui.NovelDownloadLayout
import com.pixiv.reader.feature.novel.ui.NovelSeriesListLayout
import com.pixiv.reader.feature.novel.ui.PartialChapter
import com.pixiv.reader.feature.onboarding.R as OnboardingR
import com.pixiv.reader.feature.onboarding.ui.AndroidAppearance
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupDraft
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupMode
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupScreen
import com.pixiv.reader.feature.onboarding.ui.DisclaimerMode
import com.pixiv.reader.feature.onboarding.ui.DisclaimerScreen
import com.pixiv.reader.feature.user.ui.MeAppearanceSection
import com.pixiv.reader.feature.user.ui.MeContent
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.feature.user.ui.MeSettingsCategory
import com.pixiv.reader.feature.user.ui.SettingsPage
import com.pixiv.reader.feature.viewer.R as ViewerR
import com.pixiv.reader.feature.viewer.ViewerChrome
import com.pixiv.reader.feature.viewer.ViewerFrame
import com.pixiv.reader.feature.viewer.ViewerPages
import com.pixiv.reader.feature.viewer.ViewerPosition
import com.pixiv.reader.feature.viewer.rememberViewerPosition
import com.pixiv.reader.feature.viewer.rememberViewerPull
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
        val first = compose.onNodeWithText("首页")
        val last = compose.onNodeWithText("我的")
        val dx = last.fetchSemanticsNode().boundsInRoot.center.x - first.fetchSemanticsNode().boundsInRoot.center.x
        first.performTouchInput { swipe(center, center + Offset(dx, 0f), 560) }
        verifyTabs(true, 76, "我的")
        last.performTouchInput { swipe(center, center - Offset(dx, 0f), 560) }
        verifyTabs(true, 76, "首页")
        compose.onNodeWithText("小说").performClick()
        compose.runOnIdle { width = 600 }
        verifyTabs(false, 0, "小说")
        val contentStart = compose.onNodeWithText("novel_tab").fetchSemanticsNode().boundsInRoot.left
        compose.runOnIdle { style = BottomNavBarStyle.DOCKED }
        verifyTabs(false, 0, "小说")
        assertEquals(contentStart, compose.onNodeWithText("novel_tab").fetchSemanticsNode().boundsInRoot.left, 1f)
        compose.runOnIdle { style = BottomNavBarStyle.FLOATING_CAPSULE }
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

    @Test fun floatingRailScrubsVerticallyAndOnlyDockedRailExpands() {
        val items = mainNavigationItems("首页", "作品", "小说", "关注", "我的")
        val selections = mutableListOf<String>()
        var selected by mutableStateOf("home_tab")
        var style by mutableStateOf(BottomNavBarStyle.FLOATING_CAPSULE)
        var height by mutableIntStateOf(800)
        screen {
            Box(Modifier.wrapContentSize().size(840.dp, height.dp).testTag("rail-screen")) {
                AdaptiveNavScaffold(
                    items, selected, { selected = it; selections.add(it) },
                    navBarStyle = style,
                ) { Text(selected) }
            }
        }
        val first = compose.onNodeWithText("首页")
        val last = compose.onNodeWithText("我的")
        val menu = compose.onNodeWithContentDescription("展开或收起导航栏")
        menu.assertDoesNotExist()
        val top = first.fetchSemanticsNode().boundsInRoot.center
        val bottom = last.fetchSemanticsNode().boundsInRoot.center
        val bounds = compose.onNodeWithTag("rail-screen").fetchSemanticsNode().boundsInRoot
        assertEquals(bounds.center.y, (top.y + bottom.y) / 2, 1f)
        assertEquals(bounds.left + bounds.width * 48f / 840f, top.x, 1f)
        first.performTouchInput { swipe(center, center + Offset(0f, bottom.y - top.y), 560) }
        last.assertIsSelected()
        last.performTouchInput { swipe(center, center + Offset(100f, 0f), 200) }
        compose.runOnIdle { assertEquals(listOf("me_tab"), selections) }
        last.performClick()
        compose.runOnIdle { assertEquals(listOf("me_tab", "me_tab"), selections) }
        val start = compose.onNodeWithText("me_tab").fetchSemanticsNode().boundsInRoot.left
        compose.runOnIdle { style = BottomNavBarStyle.DOCKED }
        menu.assertIsDisplayed().performClick()
        compose.waitForIdle()
        last.assertIsSelected()
        assertTrue(compose.onNodeWithText("me_tab").fetchSemanticsNode().boundsInRoot.left > start)
        menu.performClick()
        compose.waitForIdle()
        assertEquals(start, compose.onNodeWithText("me_tab").fetchSemanticsNode().boundsInRoot.left, 1f)
        compose.runOnIdle { height = 360 }
        menu.assertIsDisplayed()
        assertTrue(menu.fetchSemanticsNode().boundsInRoot.bottom <= first.fetchSemanticsNode().boundsInRoot.top)
        menu.performClick()
        compose.waitForIdle()
        assertTrue(compose.onNodeWithText("me_tab").fetchSemanticsNode().boundsInRoot.left > start)
        compose.runOnIdle { style = BottomNavBarStyle.FLOATING_CAPSULE }
        menu.assertDoesNotExist()
        last.assertIsDisplayed().assertIsSelected()
        assertEquals(start, compose.onNodeWithText("me_tab").fetchSemanticsNode().boundsInRoot.left, 1f)
        val shortBounds = compose.onNodeWithTag("rail-screen").fetchSemanticsNode().boundsInRoot
        val lastBounds = last.fetchSemanticsNode().boundsInRoot
        assertTrue(lastBounds.bottom <= shortBounds.bottom)
        assertEquals(shortBounds.center.y, (first.fetchSemanticsNode().boundsInRoot.top + lastBounds.bottom) / 2, 1f)
    }

    @Test fun profileStartsSplitAndKeepsTheSelectedPaneWhenResized() {
        var width by mutableIntStateOf(1280)
        var style by mutableStateOf(BottomNavBarStyle.DOCKED)
        var opened: MeSettingsCategory? = null
        var dirty by mutableStateOf(false)
        screen {
            val configuration = Configuration(LocalConfiguration.current).apply { screenWidthDp = width }
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                Box(Modifier.wrapContentSize().size(width.dp, 780.dp)) {
                    AdaptiveNavScaffold(
                        mainNavigationItems("首页", "作品", "小说", "关注", "我的"), "me_tab", {},
                        navBarStyle = style,
                    ) {
                        MeContent(
                            reselectKey = 0,
                            pages = PageActions {}, onOpenTalk = {}, onLogout = {}, account = { Text("Sora") },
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
        verifySplit("外观与显示", "detail · appearance")
        compose.runOnIdle { style = BottomNavBarStyle.FLOATING_CAPSULE }
        verifySplit("外观与显示", "detail · appearance")
        capture("profile-rail-600")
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

    @Test fun fanboxPlansRetryDoesNotRevealRestrictedBodyOrAllowCommentWrites() {
        var articleCount = 0
        var plans = 0
        var current by mutableStateOf("80")
        val source = object : FanboxSource {
            override suspend fun posts(cursor: String?) = error("无需动态")
            override suspend fun creators() = error("无需推荐作者")
            override suspend fun article(postId: String): FanboxArticle {
                articleCount++
                val post = FanboxPostPreview(postId, "图集 $postId", "sea", null, null, 0,
                    postId == "80", false, "", null, null, 0, 0)
                return FanboxArticle(post, listOf(FanboxSection.Paragraph("日记 $postId")), false)
            }
            override suspend fun plans(creator: String): List<FanboxPlanPreview> {
                if (++plans == 1) error("临时失败")
                return listOf(FanboxPlanPreview("月刊", null, 300))
            }
            override suspend fun replies(postId: String) = listOf(FanboxCommentPreview(null, "留言 $postId", null))
        }
        screen {
            val scope = rememberCoroutineScope()
            val controller = remember { FanboxPostController(scope, source) }
            val state by controller.state.collectAsState()
            LaunchedEffect(current) { controller.select(current, com.pixiv.reader.core.common.config.FeedFilter()) }
            FanboxPostLayout(current, state, controller, null, { _, _ -> }, { _, _ -> }, { _, _ -> }, { it.toString() })
        }
        compose.onNodeWithText("需赞助解锁").assertIsDisplayed()
        compose.onNodeWithText("日记 80").assertDoesNotExist()
        compose.onNodeWithText("留言 80").assertDoesNotExist()
        compose.onNodeWithText("重试").performClick()
        compose.onNodeWithText("300 日元/月").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, articleCount)
            assertEquals(2, plans)
            current = "81"
        }
        compose.onNodeWithText("日记 81").assertIsDisplayed()
        compose.onNodeWithText("留言 81").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("300 日元/月").assertDoesNotExist()
    }

    @Test fun notificationGroupRestoresPositionAndNeverOffersMessagesWithoutLogin() {
        var signedIn by mutableStateOf(false)
        var group by mutableStateOf<String?>(null)
        var opened = 0
        val rows = List(32) { index ->
            InboxItem(index + 1L, "通知 $index", null, null, null, true, null,
                groupTitle = "最近的关注".takeIf { index == 30 }, groupUnread = false.takeIf { index == 30 })
        }
        screen {
            val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
            holder.SaveableStateProvider(group ?: "root") {
                NotificationPage(
                    state = PagedUiState(if (group == null) rows else emptyList(), false, false, false, null),
                    item = { it }, signedIn = signedIn, groupTitle = group,
                    onBack = { group = null }, onRetry = {}, onLoadMore = {}, onOpenMessages = { opened++ },
                    onOpen = { group = it.groupTitle },
                )
            }
        }
        compose.onNodeWithText("未登录").assertIsDisplayed()
        compose.onNodeWithText("私信").assertDoesNotExist()
        compose.runOnIdle { signedIn = true }
        compose.onNodeWithText("私信").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("最近的关注"))
        compose.onNodeWithText("最近的关注").performClick()
        compose.onNodeWithText("暂无通知").assertIsDisplayed()
        compose.onNodeWithText("私信").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, opened)
            group = null
        }
        compose.onNodeWithText("最近的关注").assertIsDisplayed()
        compose.onNodeWithText("通知 0").assertDoesNotExist()
    }

    @Test fun exportSheetKeepsOtherFormatsAndChapterRangesAvailable() {
        val whole = DownloadTarget("series", 4, "EPUB", "")
        val part = DownloadTarget("series", 4, "TXT", "11")
        val rows = listOf(whole to "downloading", part to "failed")
        val exports = novelExports(null, 4, rows, { it.first }, { it.second })
        val requests = mutableListOf<Pair<String, List<Long>>>()
        screen {
            NovelDownloadLayout(
                isSeriesPage = true, hasSeries = true,
                loadDirectory = { SeriesContents(listOf(11L, 8L), filtered = false) },
                chapterId = { it }, chapterLabel = { PartialChapter(it, "分册 $it", null) },
                screenHeightDp = TabletSceneData.HEIGHT,
                exports = exports, partialScope = { it.joinToString(",") },
                onFormat = { format, selection -> requests += format.name to checkNotNull(selection).chapters },
                onDismiss = {},
            )
        }
        compose.onNodeWithText("EPUB").assertIsNotEnabled()
        compose.onNodeWithText("TXT").performClick()
        compose.onNodeWithText("自选").performClick()
        compose.onNodeWithText("分册 8").performClick()
        compose.onNodeWithText("下载失败 · 重试").assertIsDisplayed()
        compose.onNodeWithText("TXT").performClick()
        compose.onNodeWithText("EPUB").performClick()
        compose.runOnIdle {
            assertEquals(listOf("TXT" to listOf(11L, 8L), "TXT" to listOf(11L), "EPUB" to listOf(11L)), requests)
        }
    }

    @Test fun seriesSheetRetriesAndNeverPromotesFilteredSelectionToWhole() {
        var attempts = 0
        val exports = mutableListOf<SeriesSelection<Long>?>()
        screen {
            NovelDownloadLayout(
                isSeriesPage = true, hasSeries = true,
                loadDirectory = {
                    if (++attempts == 1) error("目录不完整")
                    SeriesContents(listOf(11L, 8L), filtered = true)
                },
                chapterId = { it }, chapterLabel = { PartialChapter(it, "分册 $it", null) },
                screenHeightDp = TabletSceneData.HEIGHT,
                onFormat = { _, selected -> exports += selected }, onDismiss = {},
            )
        }
        compose.onNodeWithText("TXT").assertIsNotEnabled()
        compose.onNodeWithText("加载失败，重试").performClick()
        compose.onNodeWithText("可见分册").assertIsDisplayed()
        compose.onNodeWithText("TXT").performClick()
        compose.onNodeWithText("自选").performClick()
        compose.onNodeWithText("分册 11").performClick()
        compose.onNodeWithText("TXT").performClick()
        compose.onNodeWithText("分册 8").performClick()
        compose.onNodeWithText("TXT").assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(2, attempts)
            assertEquals(listOf(SeriesSelection(listOf(11L, 8L), false), SeriesSelection(listOf(8L), false)), exports)
        }
    }

    @Test fun seriesActionsHideOnScrollReserveSpaceAndRespectPendingOperations() {
        var pending by mutableStateOf(true)
        var watchCount = 0
        var downloadCount = 0
        screen {
            CompositionLocalProvider(LocalBottomNavBarStyle provides BottomNavBarStyle.FLOATING_CAPSULE) {
                Box(Modifier.wrapContentSize().width(360.dp).fillMaxHeight()) {
                    NovelSeriesListLayout(
                        items = (1..30).toList(), key = { it.toLong() },
                        isLoading = false, isLoadingMore = false, hasMore = false, error = null,
                        onRetry = {}, onLoadMore = {},
                        isWatchlisted = false, isWatchlisting = pending, onToggleWatchlist = { watchCount++ },
                        downloading = pending, onDownload = { downloadCount++ }, header = { Text("沿岸故事") },
                    ) { item, modifier ->
                        Text("分册 $item", modifier.height(72.dp))
                    }
                }
            }
        }
        val watch = compose.onNodeWithText("追更")
        val download = compose.onNodeWithText("下载")
        watch.assertIsNotEnabled()
        download.assertIsNotEnabled()
        compose.runOnIdle { pending = false }
        val list = compose.onNode(hasScrollToIndexAction())
        list.performTouchInput { swipe(center, center - Offset(0f, 180f), 540) }
        watch.assertIsNotDisplayed()
        list.performTouchInput { swipe(center, center + Offset(0f, 260f), 540) }
        watch.assertIsDisplayed().performClick()
        download.assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, watchCount)
            assertEquals(1, downloadCount)
        }
        val barTop = watch.fetchSemanticsNode().boundsInRoot.top
        list.performScrollToNode(hasText("分册 30"))
        val last = compose.onNodeWithText("分册 30").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("末卷应能滚到操作栏上方", last.bottom <= barTop)
    }

    @Test fun comicActionsOnlyOpenReadableFirstChapterAndKeepOrderingAvailable() {
        var readable by mutableStateOf(false)
        var published by mutableStateOf(true)
        var ascending by mutableStateOf(true)
        val opened = mutableListOf<Long>()
        screen {
            CompositionLocalProvider(LocalBottomNavBarStyle provides BottomNavBarStyle.FLOATING_CAPSULE) {
                val first = ComicChapter(42L, "第 1 话", null, readable, null)
                val details = ComicDetails(
                    7L, "窗边的海", "星野", null, 1, 64, emptyList(), emptyList(), "与邻居一起种下的花。", first,
                )
                ComicWorkLayout(
                    onBack = {}, onOpenReader = { opened += it }, work = LoadState.Content(details),
                    episodes = ComicChaptersPage(ascending, LoadState.Content(listOf(
                        ComicChapterEntry(if (published) "readable" else "not_publishing", first),
                    ))),
                    retry = {}, toggleOrder = { ascending = !ascending },
                    formatLikes = Int::toString, parseColor = { null }, onLocked = {},
                )
            }
        }
        compose.onNodeWithText("从第 1 话开始").assertDoesNotExist()
        compose.onNodeWithText("第 1 话").performClick()
        compose.runOnIdle {
            assertTrue(opened.isEmpty())
            readable = true
        }
        capture("comic-actions")
        compose.onNodeWithText("从第 1 话开始").assertIsDisplayed().performClick()
        compose.onNodeWithText("正序").performClick()
        compose.onNodeWithText("倒序").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf(42L), opened)
            published = false
        }
        compose.onNodeWithText("从第 1 话开始").assertDoesNotExist()
        compose.onNodeWithText("第 1 话").assertIsNotEnabled()
    }

    @Test fun viewerActionsStayReachableWithProgressOpenAcrossWidths() {
        var width by mutableIntStateOf(TabletSceneData.WIDTH)
        var style by mutableStateOf(BottomNavBarStyle.FLOATING_CAPSULE)
        var expanded by mutableStateOf(false)
        var downloads = 0
        screen {
            CompositionLocalProvider(LocalBottomNavBarStyle provides style) {
                Box(Modifier.wrapContentSize().width(width.dp).fillMaxHeight()) {
                    val cover = painterResource(OnboardingR.drawable.preview_illust_dawn)
                    ViewerFrame(
                        pull = rememberViewerPull(false) {},
                        modifier = Modifier.testTag("viewer"),
                        content = { Image(cover, null, Modifier.fillMaxSize()) },
                    ) {
                        ViewerChrome(
                            illustId = 1L, title = "星空与海 · 1", currentIndex = 0, pageCount = 2,
                            showBars = true, menuExpanded = false, scrubberExpanded = expanded,
                            isBookmarked = false, isOriginal = false, isGif = false,
                            orientation = ViewerOrientation.HORIZONTAL, tapPaging = false, volumeKeyPaging = false,
                            onBack = {}, onOpenMenu = {}, onDismissMenu = {}, onToggleScrubber = { expanded = !expanded },
                            onBookmark = {}, onEditBookmark = {}, onDownloadCurrent = { downloads++ },
                            onWallpaper = {}, onOriginal = {}, onJumpToPage = {}, onOrientation = {},
                            onTapPaging = {}, onVolumeKeyPaging = null,
                            preview = { Image(cover, null, Modifier.fillMaxSize()) }, menuExtras = {},
                        )
                    }
                }
            }
        }
        fun verifyRow() {
            val bounds = compose.onNodeWithTag("viewer").fetchSemanticsNode().boundsInRoot
            val buttons = listOf("收藏", "下载原图", "设为壁纸", "查看原图", if (expanded) "收起页码进度" else "展开页码进度")
                .map { compose.onNodeWithContentDescription(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
            assertTrue(buttons.first().left >= bounds.left && buttons.last().right <= bounds.right)
            buttons.zipWithNext().forEach { (a, b) ->
                assertTrue(a.right <= b.left)
                assertEquals(a.center.y, b.center.y, 1f)
            }
        }
        verifyRow()
        capture("viewer-actions")
        compose.onNodeWithContentDescription("展开页码进度").performClick()
        verifyRow()
        capture("viewer-actions-progress")
        compose.runOnIdle { width = 320 }
        verifyRow()
        compose.onNodeWithContentDescription("下载原图").performClick()
        compose.runOnIdle {
            assertEquals(1, downloads)
            style = BottomNavBarStyle.DOCKED
        }
        verifyRow()
        compose.onNodeWithContentDescription("收起页码进度").performClick()
        compose.runOnIdle { assertFalse(expanded) }
    }

    @Test fun lateImageHeightCannotMoveTheSelectedShortPage() {
        var short by mutableStateOf(false)
        var mode by mutableStateOf(ViewerOrientation.SEAMLESS)
        lateinit var position: ViewerPosition
        screen {
            val current = rememberViewerPosition("sizes", 2, 5, mode)
            SideEffect { position = current }
            ViewerPages(current, zoomed = false, strip = { state ->
                LazyColumn(Modifier.fillMaxSize(), state = state) {
                    items(5) { index ->
                        val fraction = if (index == 2 && short) .15f else 1f
                        Box(Modifier.fillMaxWidth().fillParentMaxHeight(fraction).testTag("mixed-$index"))
                    }
                }
            }) { index, _ -> Box(Modifier.fillMaxSize().testTag("mixed-$index")) }
        }
        compose.onNodeWithTag("mixed-2").assertIsDisplayed()
        compose.runOnIdle { short = true }
        compose.runOnIdle {
            assertEquals(2, position.settledPage)
            mode = ViewerOrientation.VERTICAL
        }
        compose.onNodeWithTag("mixed-2").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(2, position.currentPage)
            mode = ViewerOrientation.SEAMLESS
        }
        compose.runOnIdle { assertEquals(2, position.settledPage) }
    }

    @Test fun jumpingToShortPagesAndLateLastImagePreserveTheRequestedIndex() {
        var shortLast by mutableStateOf(false)
        lateinit var position: ViewerPosition
        screen {
            val current = rememberViewerPosition("short-jump", 0, 5, ViewerOrientation.SEAMLESS)
            SideEffect { position = current }
            ViewerPages(current, zoomed = false, strip = { state ->
                LazyColumn(Modifier.fillMaxSize(), state = state) {
                    items(5) { index ->
                        val short = index == 2 || (index == 4 && shortLast)
                        Box(Modifier.fillMaxWidth().fillParentMaxHeight(if (short) .15f else 1f).testTag("jump-$index"))
                    }
                }
            }) { _, _ -> }
        }
        compose.runOnIdle { assertTrue(position.jump(2)) }
        compose.onNodeWithTag("jump-2").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(2, position.settledPage)
            assertTrue(position.jump(4))
        }
        compose.onNodeWithTag("jump-4").assertIsDisplayed()
        compose.runOnIdle { shortLast = true }
        compose.runOnIdle { assertEquals(4, position.settledPage) }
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
        var width by mutableIntStateOf(TabletSceneData.WIDTH)
        screen {
            Box(Modifier.wrapContentSize().width(width.dp)) {
                val scope = rememberCoroutineScope()
                val login = remember { LoginSession<UiMessage>(scope, { true }) { throw it } }
                login.LoginForm(
                    appIcon = rememberApplicationIcon(), errorText = { stringResource(it.res) },
                    onNetwork = { networkOpened = true }, onClose = null, savedAccounts = emptyList(),
                    onSwitch = {}, onToken = { null }, onAuthorize = { null },
                )
            }
        }
        val tablet = compose.onNodeWithTag("tablet").fetchSemanticsNode().boundsInRoot
        val scale = tablet.width / TabletSceneData.WIDTH
        fun checkButtons(expectedWidth: Int) {
            for (label in listOf("登录 Pixiv", "注册临时账号")) {
                val bounds = compose.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertEquals(label, expectedWidth * scale, bounds.width, 2f)
                assertEquals(label, 52 * scale, bounds.height, 1f)
                assertEquals(label, tablet.center.x, bounds.center.x, 1f)
            }
        }
        checkButtons(372)
        capture("login")
        compose.onNodeWithText("网络设置").performClick()
        compose.runOnIdle {
            assertTrue(networkOpened)
            width = 390
        }
        checkButtons(342)
    }

    @Test fun loginPreservesAccountActionsAndBlocksResubmission() {
        val events = mutableListOf<String>()
        screen {
            val scope = rememberCoroutineScope()
            val login = remember {
                LoginSession<UiMessage>(scope, { true }) { throw it }.also {
                    it.reject(UiMessage(AuthR.string.auth_error_network))
                }
            }
            login.LoginForm(
                appIcon = rememberApplicationIcon(), errorText = { stringResource(it.res, *it.args.toTypedArray()) },
                onNetwork = {}, onClose = null, savedAccounts = listOf(7L to "Alice"),
                onSwitch = { events += "switch:$it" },
                onToken = {
                    events += "token"
                    null
                },
                onAuthorize = { create ->
                    if (create) {
                        events += "register"
                        null
                    } else {
                        events += "login"
                        awaitCancellation()
                    }
                },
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

    @Test fun openingAppearanceNeverRewritesAnImportedFontScale() {
        val writes = mutableListOf<Float>()
        var follows by mutableStateOf(false)
        var scale by mutableStateOf(1.25f)
        screen(dark = true) {
            MeAppearanceSection(
                themeMode = ThemeMode.DARK, dynamicColor = false, colorStyleEnabled = false,
                bottomNavBarStyle = BottomNavBarStyle.DOCKED, fontScale = scale, fontFollowsSystem = follows,
                waterfallColumnsPortrait = 2, waterfallColumnsLandscape = 5, illustCompactCard = false,
                appLanguage = "zh", switchingLanguage = false, onSetThemeMode = {}, onSetDynamicColor = null,
                onSetColorStyleEnabled = {}, onSetBottomNavBarStyle = {}, onSetFontScale = { writes.add(it) },
                onSetFontFollowsSystem = {}, onSetWaterfallColumnsPortrait = {}, onSetWaterfallColumnsLandscape = {},
                onSetIllustCompactCard = {}, onSetAppLanguage = { _, _ -> }, onLanguageApplied = {},
            )
        }
        compose.runOnIdle { follows = true }
        compose.runOnIdle { scale = .6f }
        compose.runOnIdle { follows = false }
        compose.runOnIdle { assertEquals(emptyList<Float>(), writes) }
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
        compose.onNodeWithText("繁體中文").performClick()
        compose.onNodeWithText("選擇介面語言").assertIsDisplayed()
        capture("setup-traditional")
        compose.onNodeWithText("日本語").performClick()
        compose.onNodeWithText("表示言語を選択").assertIsDisplayed()
        capture("setup-japanese")
        compose.onNodeWithText("简体中文").performClick()
        compose.onNodeWithText("下一步").performClick()
        compose.onNodeWithText("主题模式").assertIsDisplayed()
        capture("setup-theme")
    }

    @Test fun tabletWizardPreviewsBothRailsAndAppliesOnlyWhenSaved() {
        var saved: AppearanceSetupDraft? = null
        screen {
            AppearanceSetupScreen(
                AppearanceSetupMode.SETTINGS, AndroidAppearance,
                AppearanceSetupDraft(appLanguage = "zh", dynamicColor = false), { saved = it },
            )
        }
        repeat(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 4 else 3) {
            compose.onNodeWithText("下一步").performClick()
            compose.waitForIdle()
        }
        compose.onNodeWithText("导航栏样式").assertIsDisplayed()
        val docked = compose.onNodeWithContentDescription("贴边栏, 导航项沿左侧排列").assertIsSelected()
        val floating = compose.onNodeWithContentDescription("悬浮胶囊, 上下滑动胶囊切换页面")
        assertTrue(docked.fetchSemanticsNode().boundsInRoot.right <= floating.fetchSemanticsNode().boundsInRoot.left)
        floating.performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(null, saved) }
        capture("wizard-navigation-floating")
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle { assertEquals(BottomNavBarStyle.FLOATING_CAPSULE, saved?.bottomNavBarStyle) }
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

    @Test fun captionNeedsApprovalAndTagSearchUsesOriginalName() {
        var caption by mutableStateOf("海边的<b>灯塔</b>")
        val calls = mutableListOf<String>()
        var searched = ""
        val translation = CaptionTranslation(
            settings = MutableStateFlow(TranslationSettings(targetLanguage = "en")), language = { "en" },
            translate = { text, approved, language ->
                assertEquals("en", approved.targetLanguage)
                calls += "$language/$text"
                "Lighthouse"
            },
            openBrowser = { _, _ -> error("样例不打开浏览器") },
        )
        screen {
            CompositionLocalProvider(LocalTextTranslator provides translation) {
                ArtworkInfo(
                    work = Illust(id = 42, title = "海边", caption = caption, tags = listOf(Tag("灯塔", "Lighthouse"))).detailWork(),
                    strings = defaultIllustDetailStrings(),
                    onOpenUser = {}, onSearchTag = { searched = it },
                    followed = false, following = false, onFollow = {}, count = { formatCount(it.toLong()) },
                    actions = emptyList(), expandable = false,
                )
            }
        }
        compose.onNodeWithText("#灯塔").performClick()
        compose.onNodeWithText("翻译").performClick()
        compose.runOnIdle {
            assertEquals("灯塔", searched)
            assertTrue(calls.isEmpty())
        }
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertTrue(calls.isEmpty()) }
        compose.onNodeWithText("翻译").performClick()
        compose.onNodeWithText("开启翻译").performClick()
        compose.onNodeWithText("Lighthouse").assertIsDisplayed()
        compose.onNodeWithText("隐藏译文").performClick()
        compose.onNodeWithText("翻译").performClick()
        compose.runOnIdle {
            assertEquals(listOf("en/海边的灯塔"), calls)
            caption = "灯塔看海"
        }
        compose.onNodeWithText("Lighthouse").assertDoesNotExist()
        compose.onNodeWithText("翻译").performClick()
        compose.runOnIdle { caption = "海边的<b>灯塔</b>" }
        compose.onNodeWithText("开启翻译").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, calls.size) }
    }

    @Test fun captionUsesVisibleTextAndBrowserFallbackNeedsItsOwnApproval() {
        val text = "灯塔\n读小说"
        val calls = mutableListOf<String>()
        val browser = mutableListOf<String>()
        val novels = mutableListOf<Long>()
        val translation = CaptionTranslation(
            settings = MutableStateFlow(TranslationSettings()), language = { "en" },
            translate = { content, _, _ ->
                calls += content
                error("private provider details")
            },
            openBrowser = { content, lang -> browser += "$lang/$content" },
        )
        screen {
            CompositionLocalProvider(
                LocalTextTranslator provides translation,
                LocalCaptionLinks provides CaptionLinks(openNovel = { novels += it }),
            ) {
                ArtworkInfo(
                    work = Illust(
                        id = 21, title = "海边",
                        caption = """灯塔<br><a href="pixiv://novels/56">读小说</a><figure>隐藏</figure>""",
                    ).detailWork(),
                    strings = defaultIllustDetailStrings(), onOpenUser = {}, onSearchTag = {},
                    followed = false, following = false, onFollow = {}, count = { formatCount(it.toLong()) },
                    actions = emptyList(), expandable = false,
                )
            }
        }
        val annotated = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsProperties.Text].single()
        val link = annotated.getLinkAnnotations(0, annotated.length).single().item
        compose.runOnIdle { requireNotNull(link.linkInteractionListener).onClick(link) }
        assertEquals(listOf(56L), novels)
        compose.onNodeWithText("翻译").performClick()
        compose.onNodeWithText("开启翻译").performClick()
        compose.onNodeWithText("private provider details").assertDoesNotExist()
        compose.onNodeWithText("在浏览器中用 Google 翻译").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertTrue(browser.isEmpty()) }
        compose.onNodeWithText("在浏览器中用 Google 翻译").performClick()
        compose.onNodeWithText("开启翻译").performClick()
        compose.runOnIdle {
            assertEquals(listOf(text), calls)
            assertEquals(listOf("en/$text"), browser)
        }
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
            translate = { _, _, _ -> error("样例不发起翻译请求") }, openBrowser = { _, _ -> error("样例不打开浏览器") },
        )
        var selected by mutableLongStateOf(0L)
        var viewerPage = -1
        val navigation = PageActions {
            if (it is Destination.Detail) selected = it.work.id
            if (it is Destination.Viewer) viewerPage = it.page
        }
        var route = ""
        var style by mutableStateOf(BottomNavBarStyle.DOCKED)
        lateinit var paging: IllustDetailPagingState
        var bookmarkEdits = 0
        var comments = 0
        screen(dark) {
            val items = rememberMainNavigationItems()
            AdaptiveNavScaffold(items, "home_tab", { route = it }, navBarStyle = style) {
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
                                    val cards = illustCards(navigation)
                                    IllustWaterfallGrid(
                                        PagedUiState(works, false, false, false, null), Illust::id, {},
                                        contentType = { if (it.isGif()) "ugoira" else "illust" },
                                    ) { item, rows ->
                                        cards.Card(item, visible = { rows }, favorite = { _, _ -> }, tag = {})
                                    }
                                }
                            }
                        },
                    ) {
                        val current = works.first()
                        val pages = works.take(2).map {
                            IllustPageInfo(it.image_urls?.large, it.image_urls?.large, it.width, it.height)
                        }
                        val state = rememberIllustDetailPagingState(pages.size)
                        SideEffect { paging = state }
                        CompositionLocalProvider(
                            LocalTextTranslator provides translation,
                            LocalBottomNavBarStyle provides style,
                        ) {
                            IllustDetailPage(
                                state = DetailSnapshot(current.id, "illust", current, current.detailWork(), loading = false, pages = pages),
                                controls = DetailControls(
                                    bookmarked = false, bookmarking = false, privateOnly = false, followed = false,
                                    following = true, watch = ToggleUiState.OFF, follow = {}, toggleWatch = {},
                                    bookmark = { error("长按误触收藏") }, edit = { bookmarkEdits++ },
                                ),
                                seed = null, cards = illustCards(navigation), related = PageSnapshot(works.drop(1), hasPage = true),
                                paging = state, onBack = null, onOpenIllust = {}, onSearchTag = {},
                                onRetry = {}, onRetryRelated = {}, onLoadMoreRelated = {},
                                onDownload = {}, onComments = { comments++ },
                            )
                        }
                    }
                }
            }
        }
        compose.onNodeWithText(data.entries.first().title, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("夏日").assertIsDisplayed()
        capture(if (dark) "home-dark" else "home")
        val firstCard = compose.onNodeWithText(data.entries.first().title, useUnmergedTree = true)
        val cardStart = firstCard.fetchSemanticsNode().boundsInRoot.left
        compose.runOnIdle { style = BottomNavBarStyle.FLOATING_CAPSULE }
        compose.onNodeWithText("首页").assertIsSelected()
        assertEquals(cardStart, firstCard.fetchSemanticsNode().boundsInRoot.left, 1f)
        capture(if (dark) "home-rail-dark" else "home-rail")
        compose.runOnIdle { style = BottomNavBarStyle.DOCKED }
        compose.onNodeWithText(data.entries.first().title, useUnmergedTree = true).performClick()
        compose.onNodeWithText("全屏").assertIsDisplayed()
        compose.onNodeWithText("翻译").assertIsDisplayed()
        compose.onNodeWithText(data.CAPTION, substring = true, useUnmergedTree = true).assertIsDisplayed()
        capture(if (dark) "detail-dark" else "detail")
        val docked = compose.onNodeWithText("评论").fetchSemanticsNode().boundsInRoot
        compose.runOnIdle { style = BottomNavBarStyle.FLOATING_CAPSULE }
        val tablet = compose.onNodeWithTag("tablet").fetchSemanticsNode().boundsInRoot
        val fullscreen = compose.onNodeWithText("全屏").assertIsDisplayed()
        val first = fullscreen.fetchSemanticsNode().boundsInRoot
        val last = compose.onNodeWithText("评论").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(first.left > tablet.left + tablet.width * 0.65f && last.right < tablet.right)
        assertTrue(last.top > docked.bottom && last.bottom < tablet.bottom)
        assertEquals(first.center.y, last.center.y, 1f)
        capture(if (dark) "detail-actions-dark" else "detail-actions")
        compose.onNode(hasText("收藏") and hasClickAction()).performTouchInput { longClick() }
        compose.runOnIdle {
            assertEquals(1, bookmarkEdits)
            paging.jumpToPage(1)
        }
        fullscreen.performClick()
        compose.onNodeWithText("评论").performClick()
        compose.runOnIdle {
            assertEquals(1, viewerPage)
            assertEquals(1, comments)
            style = BottomNavBarStyle.DOCKED
        }
        compose.runOnIdle {
            assertEquals(1, paging.currentPage)
            paging.jumpToPage(0)
        }
        assertEquals(docked.top, compose.onNodeWithText("评论").fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.onNodeWithText("小说").performClick()
        compose.runOnIdle {
            assertEquals(1L, selected)
            assertEquals("novel_tab", route)
        }
    }
}
