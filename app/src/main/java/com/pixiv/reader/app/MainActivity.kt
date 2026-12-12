package com.pixiv.reader.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import java.io.File
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import com.pixiv.reader.app.navigation.AppNavigator
import com.pixiv.reader.app.navigation.IllustDestination
import com.pixiv.reader.app.navigation.NovelDestination
import com.pixiv.reader.app.navigation.NovelSeriesDestination
import com.pixiv.reader.app.navigation.MangaSeriesDestination
import com.pixiv.reader.app.navigation.UserDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.pixiv.api.network.PixivLang
import com.pixiv.reader.app.navigation.PixivNavGraph
import com.pixiv.reader.app.security.AppLockOverlay
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.core.common.security.DeviceAuthSupport
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.DetailImageQuality
import com.pixiv.reader.core.common.config.IllustDisplayConfig
import com.pixiv.reader.core.common.config.ThemeMode
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.common.config.localeFor
import com.pixiv.reader.core.common.config.pixivLanguageCode
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.datastore.readAppLanguageSync
import com.pixiv.reader.core.datastore.readStartupPrefsSync
import com.pixiv.reader.core.network.monitor.NetworkMonitor
import com.pixiv.reader.core.network.session.SessionRepository
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.translate.TextTranslator
import com.pixiv.reader.core.network.update.AppRelease
import com.pixiv.reader.core.network.update.AppUpdateChecker
import com.pixiv.reader.core.network.update.AppUpdateDownloader
import com.pixiv.reader.core.network.update.AppUpdateVersion
import com.pixiv.reader.core.network.update.UpdateDownloadState
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.command.CommandAction
import com.pixiv.reader.core.ui.component.command.CommandPaletteDialog
import com.pixiv.reader.core.ui.component.feedback.LocalIsOnline
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.LocalOpenDownloads
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.OfflineStatusBanner
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.input.LocalVolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.input.UpdateReleaseDialog
import com.pixiv.reader.core.ui.component.input.VolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.input.launchApkInstall
import com.pixiv.reader.feature.user.R as UserR
import com.pixiv.reader.core.ui.component.feedback.toNotificationType
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.theme.LocalColorStyleEnabled
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.app.actions.AppCardActions
import com.pixiv.reader.core.ui.component.actions.CardActionsHost
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.LocalFavoriteActions
import com.pixiv.reader.core.ui.component.detail.LocalSharedTransitionScope
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.text.LocalTextTranslator
import com.pixiv.reader.core.ui.theme.Spacing
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlin.time.Duration.Companion.milliseconds

private const val STATE_PENDING_DEEP_LINK = "pendingContentDeepLink"
private const val APP_LOCK_BG_GRACE_MS = 3_000L

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var sessionRepository: SessionRepository

    @Inject
    lateinit var userPreferences: UserPreferences

    @Inject
    lateinit var networkMonitor: NetworkMonitor

    @Inject
    lateinit var downloadCompletionNotifier: DownloadCompletionNotifier

    @Inject
    lateinit var updateChecker: AppUpdateChecker

    @Inject
    lateinit var updateDownloader: AppUpdateDownloader

    @Inject
    lateinit var appCardActions: AppCardActions

    @Inject
    lateinit var favoriteActions: FavoriteActions

    @Inject
    lateinit var textTranslator: TextTranslator

    private var pendingDeepLink by mutableStateOf<Intent?>(null)
    private var pendingInvalidShare by mutableStateOf(false)
    private var appLockEnabledState by mutableStateOf(false)
    private var isAppLocked by mutableStateOf(false)
    private var isAuthenticatingLock = false
    private var backgroundedAtElapsedMs = 0L
    private val volumeKeyDispatcher = VolumeKeyDispatcher()
    private val consumedVolumeKeys = mutableSetOf<Int>()

    /** 在 Hilt 装配前同步覆盖应用语言，并同步 Locale.getDefault 与网络层 PixivLang.code。 */
    override fun attachBaseContext(newBase: Context) {
        val lang = readAppLanguageSync(newBase)
        val locale = localeFor(lang)
        // 跟随系统时须读基础 Configuration，防沿用同进程上次切换残留的 Locale.getDefault()
        val systemLocale = if (!newBase.resources.configuration.locales.isEmpty) {
            newBase.resources.configuration.locales[0]
        } else {
            Locale.getDefault()
        }
        val effectiveLocale = locale ?: systemLocale
        Locale.setDefault(effectiveLocale)
        PixivLang.code = pixivLanguageCode(effectiveLocale)
        val wrapped = if (locale != null) {
            val config = Configuration(newBase.resources.configuration)
            config.setLocale(locale)
            config.setLayoutDirection(locale)
            newBase.createConfigurationContext(config)
        } else newBase
        super.attachBaseContext(wrapped)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // 透明导航栏无 scrim，各页面自行处理 navigationBarsPadding
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        super.onCreate(savedInstanceState)
        val initialStartupPrefs = readStartupPrefsSync(this)
        applyPrivacyScreenFlag(initialStartupPrefs.privacyScreenEnabled)
        appLockEnabledState = initialStartupPrefs.appLockEnabled
        if (savedInstanceState == null && initialStartupPrefs.appLockEnabled && DeviceAuthSupport.isAvailable(this)) {
            isAppLocked = true
        }
        // 清空 launchIntent.data 防止 NavHost 装载图时提前消费，统一等引导与会话就绪后再导航
        val launchIntent = intent
        if (launchIntent?.data?.scheme?.lowercase() in setOf("pixiv", "http", "https")) {
            setIntent(Intent(launchIntent).apply { data = null })
        }
        if (savedInstanceState == null) {
            handleIntent(launchIntent)
        } else {
            pendingDeepLink = savedInstanceState.getString(STATE_PENDING_DEEP_LINK)?.let { uri ->
                Intent(Intent.ACTION_VIEW, Uri.parse(uri))
            }
        }
        setContent {
            val startupPrefs = remember { initialStartupPrefs }
            var onboardingComplete by rememberSaveable {
                mutableStateOf(startupPrefs.onboardingComplete)
            }
            val illustDetailTourComplete by userPreferences.illustDetailTourComplete
                .collectAsStateWithLifecycle(initialValue = true)
            val novelDetailTourComplete by userPreferences.novelDetailTourComplete
                .collectAsStateWithLifecycle(initialValue = true)
            val activeUid by sessionRepository.activeUid.collectAsStateWithLifecycle()
            val isLoggedIn = activeUid > 0L
            val fontScale by userPreferences.appFontScaleOverride.collectAsStateWithLifecycle(
                initialValue = startupPrefs.appFontScale.takeUnless { startupPrefs.appFontFollowsSystem },
            )
            val themeMode by userPreferences.themeMode.collectAsStateWithLifecycle(
                initialValue = startupPrefs.themeMode,
            )
            val dynamicColor by userPreferences.dynamicColor.collectAsStateWithLifecycle(
                initialValue = startupPrefs.dynamicColor,
            )
            val colorStyleEnabled by userPreferences.colorStyleEnabled.collectAsStateWithLifecycle(
                initialValue = startupPrefs.colorStyleEnabled,
            )
            val bottomNavBarStyle by userPreferences.bottomNavBarStyle.collectAsStateWithLifecycle(
                initialValue = startupPrefs.bottomNavBarStyle,
            )
            val appLockEnabled by userPreferences.appLockEnabled.collectAsStateWithLifecycle(
                initialValue = startupPrefs.appLockEnabled,
            )
            val privacyScreenEnabled by userPreferences.privacyScreenEnabled.collectAsStateWithLifecycle(
                initialValue = startupPrefs.privacyScreenEnabled,
            )
            LaunchedEffect(appLockEnabled) {
                appLockEnabledState = appLockEnabled
                if (!appLockEnabled) isAppLocked = false
            }
            LaunchedEffect(privacyScreenEnabled) {
                applyPrivacyScreenFlag(privacyScreenEnabled)
            }
            val isOnline by networkMonitor.isOnline.collectAsStateWithLifecycle(initialValue = true)
            val isUnmetered by networkMonitor.isUnmetered.collectAsStateWithLifecycle(initialValue = false)
            val isSystemDark = isSystemInDarkTheme()
            val isDark = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                else -> isSystemDark
            }
            // 应用内明暗主题覆盖系统时，同步更新系统栏图标明暗
            LaunchedEffect(isDark, isSystemDark) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
            val notificationHostState = rememberNotificationHostState()
            val updateRelease = remember { mutableStateOf<AppRelease?>(null) }
            val context = LocalContext.current
            val resources = LocalResources.current
            val lifecycleOwner = LocalLifecycleOwner.current
            val hasActiveDownloads by downloadCompletionNotifier.hasActiveDownloads
                .collectAsStateWithLifecycle()
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { granted ->
                if (granted) {
                    downloadCompletionNotifier.refreshNotification()
                }
            }
            // 仅首次出现活跃下载时申请通知权限，避免拒后反复弹窗
            LaunchedEffect(hasActiveDownloads) {
                if (hasActiveDownloads && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted && !userPreferences.notificationPermissionPrompted.first()) {
                        userPreferences.setNotificationPermissionPrompted(true)
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
            // 仅 STARTED 前台订阅应用内提示，退后台自动取消以交由系统通知栏避免双响
            LaunchedEffect(lifecycleOwner) {
                lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    downloadCompletionNotifier.events.collect { msg ->
                        notificationHostState.show(
                            resources.getString(msg.res, *msg.args.toTypedArray()),
                            type = msg.type.toNotificationType(),
                        )
                    }
                }
            }
            LaunchedEffect(pendingInvalidShare) {
                if (pendingInvalidShare) {
                    pendingInvalidShare = false
                    notificationHostState.show(
                        text = resources.getString(R.string.shared_link_invalid),
                        type = NotificationType.Error,
                    )
                }
            }
            val updateDownloadState by updateDownloader.state.collectAsStateWithLifecycle()
            var lastNotifiedUpdateApk by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(updateDownloadState) {
                val ready = updateDownloadState as? UpdateDownloadState.ReadyToInstall ?: return@LaunchedEffect
                val apkPath = ready.apkFile.absolutePath
                if (lastNotifiedUpdateApk == apkPath) return@LaunchedEffect
                lastNotifiedUpdateApk = apkPath
                // 弹窗切入后台下载后，完成后通过右上角通知提供一键安装入口
                if (updateRelease.value == null) {
                    notificationHostState.show(
                        text = resources.getString(CoreUiR.string.update_bg_ready_toast, ready.tagName),
                        type = NotificationType.Success,
                        actionText = resources.getString(CoreUiR.string.update_action_install_now),
                        onAction = { launchApkInstall(context, ready.apkFile) },
                    )
                }
            }
            LaunchedEffect(Unit) {
                if (!userPreferences.autoUpdate.first()) return@LaunchedEffect
                val channel = userPreferences.updateChannel.first()
                updateChecker.latestRelease(channel).onSuccess { release ->
                    val localVersion = packageManager.getPackageInfo(packageName, 0)
                        .versionName.orEmpty()
                    // release == null 表示仓库尚无 Release（404）
                    if (release != null && AppUpdateVersion.isNewer(localVersion, release.tagName)) {
                        updateRelease.value = release
                    }
                }
            }
            // 三层触发（ON_RESUME / 登录态就绪 / 800ms 兜底）防冷启动首帧或会话恢复晚于首次 ON_RESUME 漏检
            val clipboardLinkPrompt by userPreferences.clipboardLinkPrompt.collectAsStateWithLifecycle(
                initialValue = true
            )
            val hideR18 by userPreferences.hideR18.collectAsStateWithLifecycle(initialValue = false)
            val hideAi by userPreferences.hideAi.collectAsStateWithLifecycle(initialValue = false)
            val waterfallColumnsPortrait by userPreferences.waterfallColumnsPortrait.collectAsStateWithLifecycle(initialValue = 0)
            val waterfallColumnsLandscape by userPreferences.waterfallColumnsLandscape.collectAsStateWithLifecycle(initialValue = 0)
            val illustCompactCard by userPreferences.illustCompactCard.collectAsStateWithLifecycle(initialValue = false)
            val thumbImageQuality by userPreferences.thumbImageQuality.collectAsStateWithLifecycle(initialValue = ThumbImageQuality.MEDIUM)
            val detailImageQuality by userPreferences.detailImageQuality.collectAsStateWithLifecycle(initialValue = DetailImageQuality.LARGE)
            val navController = rememberNavController()
            val navigator = remember(navController) { AppNavigator(navController) }
            val lastHandledClip = rememberSaveable { mutableStateOf<String?>(null) }
            var commandPaletteOpen by rememberSaveable { mutableStateOf(false) }
            val currentIsLoggedIn by rememberUpdatedState(isLoggedIn)
            val currentClipboardPrompt by rememberUpdatedState(clipboardLinkPrompt)
            fun triggerClipboardCheck() = checkClipboardLink(context, navController, notificationHostState, lastHandledClip)
            fun openDownloadsRoute() {
                if (navController.currentDestination?.route != com.pixiv.reader.app.navigation.ROUTE_DOWNLOADS) {
                    navController.navigate(com.pixiv.reader.app.navigation.ROUTE_DOWNLOADS) {
                        launchSingleTop = true
                    }
                }
            }
            fun launchPref(block: suspend () -> Unit) {
                lifecycleScope.launch { runCatching { block() } }
            }
            fun openExternalUrl(url: String) {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME && currentIsLoggedIn && currentClipboardPrompt) {
                        triggerClipboardCheck()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            LaunchedEffect(isLoggedIn, clipboardLinkPrompt) {
                if (isLoggedIn && clipboardLinkPrompt &&
                    lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                ) {
                    triggerClipboardCheck()
                }
            }
            LaunchedEffect(Unit) {
                delay(800.milliseconds)
                if (currentIsLoggedIn && currentClipboardPrompt) triggerClipboardCheck()
            }
            StandardFontSize(fontScale) {
            PixivReaderTheme(
                darkTheme = isDark,
                dynamicColor = dynamicColor,
            ) {
                CompositionLocalProvider(
                    LocalColorStyleEnabled provides colorStyleEnabled,
                    LocalBottomNavBarStyle provides bottomNavBarStyle,
                    LocalContentFilter provides ContentFilterConfig(hideR18 = hideR18, hideAi = hideAi),
                    LocalIllustDisplayConfig provides IllustDisplayConfig(
                        portraitColumns = waterfallColumnsPortrait,
                        landscapeColumns = waterfallColumnsLandscape,
                        compactCard = illustCompactCard,
                        thumbQuality = thumbImageQuality,
                        detailQuality = detailImageQuality,
                        isUnmeteredNetwork = isUnmetered,
                    ),
                    LocalIsOnline provides isOnline,
                    LocalOpenDownloads provides (if (isLoggedIn) ::openDownloadsRoute else null),
                    LocalVolumeKeyDispatcher provides volumeKeyDispatcher,
                ) {
                    // 不消费系统栏 insets，让 MainShell 底栏与阅读器等沉浸页自行处理
                    Scaffold(
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    ) { padding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding)
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown &&
                                        (event.isCtrlPressed || event.isMetaPressed) &&
                                        event.key == Key.K &&
                                        currentIsLoggedIn
                                    ) {
                                        commandPaletteOpen = !commandPaletteOpen
                                        true
                                    } else {
                                        false
                                    }
                                }
                                .onKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown &&
                                        event.key == Key.Escape &&
                                        !commandPaletteOpen &&
                                        navController.previousBackStackEntry != null
                                    ) {
                                        navController.navigateUp()
                                        true
                                    } else {
                                        false
                                    }
                                },
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                OfflineStatusBanner(
                                    isOnline = isOnline,
                                    onOpenDownloads = if (isLoggedIn) ::openDownloadsRoute else null,
                                )
                                // SharedTransitionLayout 提升至根部，使内层 Tab 与外层详情跨 NavHost 共用同一坐标系
                                SharedTransitionLayout(modifier = Modifier.weight(1f).fillMaxSize()) {
                                    CompositionLocalProvider(
                                        LocalSharedTransitionScope provides this,
                                        LocalFavoriteActions provides favoriteActions,
                                        LocalTextTranslator provides textTranslator,
                                        LocalNotificationHostState provides notificationHostState,
                                    ) {
                                        CardActionsHost(
                                            actions = appCardActions,
                                            favoriteActions = favoriteActions,
                                        ) {
                                            PixivNavGraph(
                                                activeUid = activeUid,
                                                onboardingComplete = onboardingComplete,
                                                onCompleteOnboarding = {
                                                    onboardingComplete = true
                                                    launchPref { userPreferences.setOnboardingComplete(true) }
                                                },
                                                onLogout = { sessionRepository.logout() },
                                                navController = navController,
                                                pendingDeepLink = pendingDeepLink,
                                                onDeepLinkHandled = { handled ->
                                                    if (pendingDeepLink === handled) pendingDeepLink = null
                                                },
                                                illustDetailTourComplete = illustDetailTourComplete,
                                                onCompleteIllustDetailTour = {
                                                    launchPref { userPreferences.setIllustDetailTourComplete(true) }
                                                },
                                                novelDetailTourComplete = novelDetailTourComplete,
                                                onCompleteNovelDetailTour = {
                                                    launchPref { userPreferences.setNovelDetailTourComplete(true) }
                                                },
                                                onResetDetailTours = { launchPref { userPreferences.resetDetailTours() } },
                                            )
                                        }
                                    }
                                }
                            }
                            if (commandPaletteOpen && isLoggedIn) {
                                val cmdActions = listOf(
                                    CommandAction(
                                        id = "cmd_search",
                                        title = stringResource(R.string.cmd_nav_search),
                                        icon = Icons.Filled.Search,
                                        keywords = "search discover find 发现 搜索",
                                        onRun = { navController.navigate("main?search=") { launchSingleTop = true } },
                                    ),
                                    CommandAction(
                                        id = "cmd_bookmarks",
                                        title = stringResource(R.string.cmd_nav_bookmarks),
                                        icon = Icons.Filled.Favorite,
                                        keywords = "bookmark favorite 收藏",
                                        onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_BOOKMARKS) { launchSingleTop = true } },
                                    ),
                                    CommandAction(
                                        id = "cmd_downloads",
                                        title = stringResource(R.string.cmd_nav_downloads),
                                        icon = Icons.Filled.Download,
                                        keywords = "download offline 下载 离线",
                                        onRun = ::openDownloadsRoute,
                                    ),
                                    CommandAction(
                                        id = "cmd_read_later",
                                        title = stringResource(R.string.cmd_nav_read_later),
                                        icon = Icons.Filled.Schedule,
                                        keywords = "read later 稍后再看",
                                        onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_READ_LATER) { launchSingleTop = true } },
                                    ),
                                    CommandAction(
                                        id = "cmd_history",
                                        title = stringResource(R.string.cmd_nav_history),
                                        icon = Icons.Filled.History,
                                        keywords = "history 历史",
                                        onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_HISTORY) { launchSingleTop = true } },
                                    ),
                                    CommandAction(
                                        id = "cmd_watchlist",
                                        title = stringResource(R.string.cmd_nav_watchlist),
                                        icon = Icons.Filled.Bookmark,
                                        keywords = "watchlist 追更",
                                        onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_WATCHLIST) { launchSingleTop = true } },
                                    ),
                                    CommandAction(
                                        id = "cmd_notifications",
                                        title = stringResource(R.string.cmd_nav_notifications),
                                        icon = Icons.Filled.Notifications,
                                        keywords = "notification message 通知 消息",
                                        onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_NOTIFICATION) { launchSingleTop = true } },
                                    ),
                                    CommandAction(
                                        id = "cmd_blocked",
                                        title = stringResource(R.string.cmd_nav_blocked),
                                        icon = Icons.Filled.Block,
                                        keywords = "block mute filter 屏蔽 过滤",
                                        onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_BLOCKED) { launchSingleTop = true } },
                                    ),
                                    CommandAction(
                                        id = "cmd_comic",
                                        title = stringResource(R.string.cmd_nav_comic),
                                        icon = Icons.AutoMirrored.Filled.MenuBook,
                                        keywords = "comic 漫画",
                                        onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_COMIC_HOME) { launchSingleTop = true } },
                                    ),
                                    CommandAction(
                                        id = "cmd_fanbox",
                                        title = stringResource(R.string.cmd_nav_fanbox),
                                        icon = Icons.Filled.Star,
                                        keywords = "fanbox 赞助",
                                        onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_FANBOX_HOME) { launchSingleTop = true } },
                                    ),
                                )
                                CommandPaletteDialog(
                                    actions = cmdActions,
                                    onDismiss = { commandPaletteOpen = false },
                                    onOpenIllust = navigator::openIllust,
                                    onOpenNovel = navigator::openNovel,
                                    onOpenUser = navigator::openUser,
                                    onOpenSeries = navigator::openSeries,
                                    onOpenMangaSeries = navigator::openMangaSeries,
                                    onSearchKeyword = { kw -> navController.navigate("main?search=${Uri.encode(kw)}") },
                                )
                            }
                            // 置于 LocalNotificationHostState 提供域外层，由根宿主统一在右上角安全区渲染
                            NotificationHost(
                                state = notificationHostState,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .windowInsetsPadding(
                                        WindowInsets.safeDrawing.only(
                                            WindowInsetsSides.Top + WindowInsetsSides.End,
                                        ),
                                    )
                                    .padding(top = Spacing.sm, end = Spacing.md),
                            )
                        }
                    }
                    updateRelease.value?.let { release ->
                        UpdateReleaseDialog(
                            release = release,
                            title = stringResource(UserR.string.me_update_available_title, release.tagName),
                            dismissText = stringResource(UserR.string.me_update_later),
                            downloadState = updateDownloadState,
                            onStartDownload = {
                                if (!updateDownloader.startDownload(release)) {
                                    openExternalUrl(release.htmlUrl)
                                    updateRelease.value = null
                                }
                            },
                            onCancelDownload = updateDownloader::cancel,
                            onOpenBrowser = { openExternalUrl(release.htmlUrl) },
                            onDismiss = { updateRelease.value = null },
                        )
                    }
                }
                if (isAppLocked) {
                    AppLockOverlay(
                        onUnlocked = {
                            isAppLocked = false
                            backgroundedAtElapsedMs = 0L
                        },
                        onAuthenticatingChanged = { isAuthenticatingLock = it },
                    )
                }
            }
            }
        }
    }

    // 在窗口分发前配对拦截音量键，AndroidX 的父类实现标记为库内 API。
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (volumeKeyDispatcher.dispatch(code)) {
                        consumedVolumeKeys.add(code)
                        return true
                    }
                }
                KeyEvent.ACTION_UP -> {
                    if (consumedVolumeKeys.remove(code)) return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        val bgAt = backgroundedAtElapsedMs
        backgroundedAtElapsedMs = 0L
        // 退至后台超过宽限时间回前台重新上锁（避免短暂切系统弹窗/分享/文件选择器反复打断）
        if (
            appLockEnabledState &&
            !isAppLocked &&
            !isAuthenticatingLock &&
            bgAt > 0L &&
            (SystemClock.elapsedRealtime() - bgAt) >= APP_LOCK_BG_GRACE_MS &&
            DeviceAuthSupport.isAvailable(this)
        ) {
            isAppLocked = true
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !isAuthenticatingLock && appLockEnabledState) {
            backgroundedAtElapsedMs = SystemClock.elapsedRealtime()
        }
    }

    private fun applyPrivacyScreenFlag(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // OAuth 回调已由会话层消费，仅持久化待导航的内容深链
        pendingDeepLink?.dataString?.let { outState.putString(STATE_PENDING_DEEP_LINK, it) }
    }

@Composable
private fun StandardFontSize(fontScale: Float?, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides (if (fontScale == null) d else Density(d.density, fontScale = fontScale)),
        content = content,
    )
}

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            if (intent.type?.startsWith("image/") == true) {
                val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                val cachedUri = streamUri?.let(::copySharedImageToCache)
                if (cachedUri == null) {
                    pendingInvalidShare = true
                    return
                }
                pendingDeepLink = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("pixiv://reverse_search?uri=${Uri.encode(cachedUri.toString())}"),
                )
                return
            }
            val link = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.let { PixivUrlParser.parse(it.toString()) }
            if (link == null) {
                pendingInvalidShare = true
                return
            }
            pendingDeepLink = buildInternalLinkIntent(link.type, link.id, link.tag)
            return
        }
        val uri = intent?.data ?: return
        when (uri.scheme?.lowercase()) {
            "http", "https" -> {
                val link = PixivUrlParser.parse(uri.toString()) ?: return
                pendingDeepLink = buildInternalLinkIntent(link.type, link.id, link.tag)
            }
            "pixiv" -> {
                if (uri.host == "account" && uri.path == "/login") {
                    // OAuth 库可能只校验 scheme，先按 host/path 区分登录回调 pixiv://account/login 与作品深链
                    if (sessionRepository.isOAuthCallback(uri)) sessionRepository.onOAuthCallback(uri)
                } else if (uri.host in setOf(
                    "illust", "novel", "series", "manga_series", "tag", "reader", "user",
                    "downloads", "reverse_search", "discover", "illust_ranking", "bookmarks", "read_later",
                )) {
                    // 重建仅含 URI 的 Intent，防外部任务标志触发 Navigation 重启 Activity
                    pendingDeepLink = Intent(Intent.ACTION_VIEW, uri)
                }
            }
        }
    }

    /** 将外部应用通过 ACTION_SEND 分享的图片落盘到 cache，避免临时 URI 授权在跨导航或解锁后失效。 */
    private fun copySharedImageToCache(source: Uri): Uri? = runCatching {
        val dir = File(cacheDir, "reverse_search").apply { mkdirs() }
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
        val target = File(dir, "shared_${System.currentTimeMillis()}.img")
        contentResolver.openInputStream(source)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        if (target.length() <= 0L) {
            target.delete()
            return null
        }
        Uri.fromFile(target)
    }.getOrNull()

    private fun buildInternalLinkIntent(type: PixivLinkType, id: Long, tag: String? = null): Intent {
        if (type == PixivLinkType.TAG) {
            return Intent(Intent.ACTION_VIEW, Uri.parse("pixiv://tag/${Uri.encode(tag.orEmpty())}"))
        }
        val host = when (type) {
            PixivLinkType.ILLUST -> "illust"
            PixivLinkType.NOVEL -> "novel"
            PixivLinkType.SERIES -> "series"
            PixivLinkType.MANGA_SERIES -> "manga_series"
            PixivLinkType.USER -> "user"
            PixivLinkType.TAG -> "tag"
        }
        return Intent(Intent.ACTION_VIEW, Uri.parse("pixiv://$host/$id"))
    }
}

private fun checkClipboardLink(
    context: Context,
    navController: NavHostController,
    notificationState: NotificationHostState,
    lastHandledClip: MutableState<String?>,
) {
    val text = readClipboardText(context) ?: return
    val link = PixivUrlParser.parse(text) ?: return
    if (text == lastHandledClip.value) return
    val currentEntry = navController.currentBackStackEntry
    val alreadyOnTarget = when (link.type) {
        PixivLinkType.ILLUST -> currentEntry?.destination?.hasRoute<IllustDestination>() == true &&
            currentEntry.toRoute<IllustDestination>().illustId == link.id
        PixivLinkType.NOVEL -> currentEntry?.destination?.hasRoute<NovelDestination>() == true &&
            currentEntry.toRoute<NovelDestination>().novelId == link.id
        PixivLinkType.SERIES -> currentEntry?.destination?.hasRoute<NovelSeriesDestination>() == true &&
            currentEntry.toRoute<NovelSeriesDestination>().seriesId == link.id
        PixivLinkType.MANGA_SERIES -> currentEntry?.destination?.hasRoute<MangaSeriesDestination>() == true &&
            currentEntry.toRoute<MangaSeriesDestination>().seriesId == link.id
        PixivLinkType.USER -> currentEntry?.destination?.hasRoute<UserDestination>() == true &&
            currentEntry.toRoute<UserDestination>().userId == link.id
        PixivLinkType.TAG -> false
    }
    if (alreadyOnTarget) {
        lastHandledClip.value = text
        return
    }
    val message = when (link.type) {
        PixivLinkType.ILLUST -> context.getString(R.string.clipboard_link_illust)
        PixivLinkType.NOVEL -> context.getString(R.string.clipboard_link_novel)
        PixivLinkType.SERIES -> context.getString(R.string.clipboard_link_series)
        PixivLinkType.MANGA_SERIES -> context.getString(R.string.clipboard_link_manga_series)
        PixivLinkType.USER -> context.getString(R.string.clipboard_link_user)
        PixivLinkType.TAG -> context.getString(R.string.clipboard_link_tag, link.tag.orEmpty())
    }
    // 展示一次即记住，避免用户忽略或划掉后每次回前台反复弹窗打扰
    lastHandledClip.value = text
    notificationState.show(
        text = message,
        type = NotificationType.Info,
        actionText = context.getString(R.string.clipboard_link_open),
        onAction = {
            val navigator = AppNavigator(navController)
            when (link.type) {
                PixivLinkType.ILLUST -> navigator.openIllust(link.id)
                PixivLinkType.NOVEL -> navigator.openNovel(link.id)
                PixivLinkType.SERIES -> navigator.openSeries(link.id)
                PixivLinkType.MANGA_SERIES -> navigator.openMangaSeries(link.id)
                PixivLinkType.USER -> navigator.openUser(link.id)
                PixivLinkType.TAG -> navController.navigate("main?search=${Uri.encode(link.tag.orEmpty())}")
            }
        },
    )
}

private fun readClipboardText(context: Context): String? {
    val clip =
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager) ?: return null
    val items = clip.primaryClip ?: return null
    for (i in 0 until items.itemCount) {
        val item = items.getItemAt(i) ?: continue
        val text = item.text?.toString()
        if (!text.isNullOrBlank()) return text
        // 部分 App 分享链接存在 uri 项而非 text 项
        val uriText = item.uri?.toString()
        if (!uriText.isNullOrBlank() && uriText.startsWith("http")) return uriText
    }
    return null
}


