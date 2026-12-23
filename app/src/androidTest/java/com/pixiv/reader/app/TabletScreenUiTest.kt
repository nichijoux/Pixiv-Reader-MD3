package com.pixiv.reader.app

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.Tag
import com.pixiv.api.model.User
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.ugoira.UgoiraState
import com.pixiv.reader.core.ui.component.detail.IllustDetailContent
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.AdaptiveNavScaffold
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.core.ui.component.layout.mainNavigationItems
import com.pixiv.reader.core.ui.component.text.CaptionTranslation
import com.pixiv.reader.core.ui.component.text.LocalTextTranslator
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.feature.auth.AuthUiState
import com.pixiv.reader.feature.auth.LoginScreen
import com.pixiv.reader.feature.home.HomeFeedChips
import com.pixiv.reader.feature.home.HomeSearchBar
import com.pixiv.reader.feature.home.HomeTopBar
import com.pixiv.reader.feature.onboarding.R as OnboardingR
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupDraft
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupMode
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupScreen
import com.pixiv.reader.feature.onboarding.ui.DisclaimerMode
import com.pixiv.reader.feature.onboarding.ui.DisclaimerScreen
import java.io.File
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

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

    @Test fun appearance() {
        screen {
            AppearanceSetupScreen(AppearanceSetupMode.STARTUP, AppearanceSetupDraft(appLanguage = "zh", dynamicColor = false), {})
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
