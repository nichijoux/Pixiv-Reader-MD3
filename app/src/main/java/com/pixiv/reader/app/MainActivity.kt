package com.pixiv.reader.app

import android.Manifest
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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.pixiv.reader.app.navigation.AppNavigator
import androidx.navigation.compose.rememberNavController
import com.pixiv.api.network.PixivLang
import com.pixiv.reader.app.navigation.PixivNavGraph
import com.pixiv.reader.app.security.AppLockOverlay
import com.pixiv.reader.app.startup.StartupStage
import com.pixiv.reader.app.startup.resolveInitialAppearanceSetupComplete
import com.pixiv.reader.app.startup.resolveStartupStage
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.core.common.security.DeviceAuthSupport
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.DetailImageQuality
import com.pixiv.reader.core.common.config.IllustDisplayConfig
import com.pixiv.reader.core.common.config.ThemeMode
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.common.config.localeFor
import com.pixiv.reader.core.common.config.pixivLanguageCode
import com.pixiv.reader.core.datastore.CURRENT_DISCLAIMER_VERSION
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
import com.pixiv.reader.core.ui.component.feedback.LocalIsOnline
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.LocalOpenDownloads
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.OfflineStatusBanner
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.input.LocalVolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.input.LocalVolumeKeyPagingEnabled
import com.pixiv.reader.core.ui.component.input.UpdateReleaseDialog
import com.pixiv.reader.core.ui.component.input.VolumeKeyDispatcher
import com.pixiv.reader.core.ui.component.input.launchApkInstall
import com.pixiv.reader.feature.onboarding.R as OnboardingR
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupDraft
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupMode
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupScreen
import com.pixiv.reader.feature.onboarding.ui.DisclaimerMode
import com.pixiv.reader.feature.onboarding.ui.DisclaimerScreen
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
import com.pixiv.reader.core.ui.component.grid.LocalOnCompactCardChange
import com.pixiv.reader.core.ui.component.text.LocalTextTranslator
import com.pixiv.reader.core.ui.theme.Spacing
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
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
    private val installedVersion by lazy {
        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
    }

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
        if (initialStartupPrefs.appLockEnabled && DeviceAuthSupport.isAvailable(this)) {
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
            val disclaimerAcceptedVersion by userPreferences.disclaimerAcceptedVersion.collectAsStateWithLifecycle(
                initialValue = startupPrefs.disclaimerAcceptedVersion,
            )
            val initialAppearanceSetupComplete = remember {
                resolveInitialAppearanceSetupComplete(
                    stored = startupPrefs.appearanceSetupComplete,
                    onboardingComplete = startupPrefs.onboardingComplete,
                    activeUid = sessionRepository.activeUid.value,
                )
            }
            val storedAppearanceSetupComplete by userPreferences.appearanceSetupComplete.collectAsStateWithLifecycle(
                initialValue = startupPrefs.appearanceSetupComplete,
            )
            val appearanceSetupComplete = storedAppearanceSetupComplete ?: initialAppearanceSetupComplete
            LaunchedEffect(Unit) {
                if (startupPrefs.appearanceSetupComplete == null) {
                    runCatching { userPreferences.setAppearanceSetupComplete(initialAppearanceSetupComplete) }
                }
            }
            var savingDisclaimer by remember { mutableStateOf(false) }
            var disclaimerSaveError by remember { mutableStateOf<String?>(null) }
            var savingAppearanceSetup by remember { mutableStateOf(false) }
            var appearanceSetupErrorRes by remember { mutableStateOf<Int?>(null) }
            var pendingLanguageRecreate by remember { mutableStateOf(false) }
            val resolvedStartupStage = resolveStartupStage(
                disclaimerAcceptedVersion = disclaimerAcceptedVersion,
                appearanceSetupComplete = appearanceSetupComplete,
            )
            // 语言变更落盘后到 recreate() 生效前保持停留在向导页，避免主壳以旧语言闪现一帧
            val startupStage = if (pendingLanguageRecreate) {
                StartupStage.APPEARANCE_SETUP
            } else {
                resolvedStartupStage
            }
            val startupReady = startupStage == StartupStage.READY && !isAppLocked
            var autoUpdateChecked by rememberSaveable { mutableStateOf(false) }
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
            // 仅首次出现活跃下载时申请通知权限，避免拒后反复弹窗；前置门控未完成时不打扰
            LaunchedEffect(startupReady, hasActiveDownloads) {
                if (startupReady && hasActiveDownloads && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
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
            // 仅 STARTED 前台且已完成前置门控时订阅应用内提示，退后台自动取消以交由系统通知栏避免双响
            LaunchedEffect(lifecycleOwner, startupReady) {
                if (!startupReady) return@LaunchedEffect
                lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    downloadCompletionNotifier.events.collect { msg ->
                        notificationHostState.show(
                            resources.getString(msg.res, *msg.args.toTypedArray()),
                            type = msg.type.toNotificationType(),
                        )
                    }
                }
            }
            LaunchedEffect(startupReady, pendingInvalidShare) {
                if (startupReady && pendingInvalidShare) {
                    pendingInvalidShare = false
                    notificationHostState.show(
                        text = resources.getString(R.string.shared_link_invalid),
                        type = NotificationType.Error,
                    )
                }
            }
            val updateDownloadState by updateDownloader.state.collectAsStateWithLifecycle()
            var lastNotifiedUpdateApk by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(startupReady, updateDownloadState) {
                if (!startupReady) return@LaunchedEffect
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
            LaunchedEffect(startupReady) {
                if (!startupReady || autoUpdateChecked) return@LaunchedEffect
                autoUpdateChecked = true
                if (!userPreferences.autoUpdate.first()) return@LaunchedEffect
                val channel = userPreferences.updateChannel.first()
                updateChecker.latestRelease(channel).onSuccess { release ->
                    // release == null 表示仓库尚无 Release（404）
                    if (release != null && AppUpdateVersion.isNewer(installedVersion, release.tagName)) {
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
            val appLanguage by userPreferences.appLanguage.collectAsStateWithLifecycle(
                initialValue = startupPrefs.appLanguage,
            )
            val waterfallColumnsPortrait by userPreferences.waterfallColumnsPortrait.collectAsStateWithLifecycle(initialValue = 0)
            val waterfallColumnsLandscape by userPreferences.waterfallColumnsLandscape.collectAsStateWithLifecycle(initialValue = 0)
            val illustCompactCard by userPreferences.illustCompactCard.collectAsStateWithLifecycle(
                initialValue = startupPrefs.illustCompactCard,
            )
            var pendingCompactCard by remember { mutableStateOf<Boolean?>(null) }
            LaunchedEffect(illustCompactCard, pendingCompactCard) {
                if (pendingCompactCard == illustCompactCard) pendingCompactCard = null
            }
            val effectiveCompactCard = pendingCompactCard ?: illustCompactCard
            val currentAppearanceDraft = AppearanceSetupDraft(
                appLanguage = appLanguage,
                themeMode = themeMode,
                dynamicColor = dynamicColor,
                colorStyleEnabled = colorStyleEnabled,
                bottomNavBarStyle = bottomNavBarStyle,
                illustCompactCard = effectiveCompactCard,
                waterfallColumnsPortrait = waterfallColumnsPortrait,
                waterfallColumnsLandscape = waterfallColumnsLandscape,
            )
            val onCompactCardChange = remember {
                { compact: Boolean ->
                    pendingCompactCard = compact
                    lifecycleScope.launch {
                        runCatching { userPreferences.setIllustCompactCard(compact) }
                            .onFailure {
                                if (pendingCompactCard == compact) pendingCompactCard = null
                            }
                    }
                    Unit
                }
            }
            val thumbImageQuality by userPreferences.thumbImageQuality.collectAsStateWithLifecycle(initialValue = ThumbImageQuality.MEDIUM)
            val detailImageQuality by userPreferences.detailImageQuality.collectAsStateWithLifecycle(initialValue = DetailImageQuality.LARGE)
            val doubleTapBookmark by userPreferences.doubleTapBookmark.collectAsStateWithLifecycle(initialValue = true)
            val volumeKeyPaging by userPreferences.viewerVolumeKeyPaging.collectAsStateWithLifecycle(initialValue = false)
            val navController = rememberNavController()
            val navigator = remember(navController) { AppNavigator(navController) }
            val lastHandledClip = rememberSaveable { mutableStateOf<String?>(null) }
            var commandPaletteOpen by rememberSaveable { mutableStateOf(false) }
            val currentIsLoggedIn by rememberUpdatedState(isLoggedIn)
            val currentClipboardPrompt by rememberUpdatedState(clipboardLinkPrompt)
            val currentStartupReady by rememberUpdatedState(startupReady)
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
                    if (event == Lifecycle.Event.ON_RESUME && currentStartupReady && currentIsLoggedIn && currentClipboardPrompt) {
                        triggerClipboardCheck()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            LaunchedEffect(startupReady, isLoggedIn, clipboardLinkPrompt) {
                if (startupReady && isLoggedIn && clipboardLinkPrompt &&
                    lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                ) {
                    triggerClipboardCheck()
                }
            }
            LaunchedEffect(startupReady) {
                if (!startupReady) return@LaunchedEffect
                delay(800.milliseconds)
                if (currentStartupReady && currentIsLoggedIn && currentClipboardPrompt) triggerClipboardCheck()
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
                        compactCard = effectiveCompactCard,
                        thumbQuality = thumbImageQuality,
                        detailQuality = detailImageQuality,
                        isUnmeteredNetwork = isUnmetered,
                        doubleTapBookmark = doubleTapBookmark,
                    ),
                    LocalOnCompactCardChange provides onCompactCardChange,
                    LocalIsOnline provides isOnline,
                    LocalOpenDownloads provides (if (isLoggedIn) ::openDownloadsRoute else null),
                    LocalVolumeKeyDispatcher provides volumeKeyDispatcher,
                    LocalVolumeKeyPagingEnabled provides volumeKeyPaging,
                ) {
                    val motionScheme = MaterialTheme.motionScheme
                    AnimatedContent(
                        targetState = startupStage,
                        transitionSpec = {
                            fadeIn(motionScheme.defaultEffectsSpec()) togetherWith
                                fadeOut(motionScheme.fastEffectsSpec())
                        },
                        label = "startupStage",
                    ) { stage ->
                        when (stage) {
                        StartupStage.DISCLAIMER -> {
                            DisclaimerScreen(
                                mode = DisclaimerMode.REQUIRED,
                                saving = savingDisclaimer,
                                errorMessage = disclaimerSaveError,
                                onAccept = {
                                    if (savingDisclaimer) return@DisclaimerScreen
                                    savingDisclaimer = true
                                    disclaimerSaveError = null
                                    lifecycleScope.launch {
                                        runCatching {
                                            userPreferences.setDisclaimerAcceptedVersion(CURRENT_DISCLAIMER_VERSION)
                                        }.onFailure {
                                            disclaimerSaveError = resources.getString(OnboardingR.string.disclaimer_save_failed)
                                        }
                                        savingDisclaimer = false
                                    }
                                },
                                onDecline = {
                                    pendingDeepLink = null
                                    pendingInvalidShare = false
                                    finish()
                                },
                            )
                        }

                        StartupStage.APPEARANCE_SETUP -> {
                            AppearanceSetupScreen(
                                mode = AppearanceSetupMode.STARTUP,
                                initialDraft = currentAppearanceDraft,
                                saving = savingAppearanceSetup,
                                errorMessageRes = appearanceSetupErrorRes,
                                onApply = { draft ->
                                    if (savingAppearanceSetup) return@AppearanceSetupScreen
                                    val languageChanged = draft.appLanguage != currentAppearanceDraft.appLanguage
                                    savingAppearanceSetup = true
                                    appearanceSetupErrorRes = null
                                    if (languageChanged) pendingLanguageRecreate = true
                                    lifecycleScope.launch {
                                        try {
                                            userPreferences.applyAppearanceSetup(
                                                appLanguage = draft.appLanguage,
                                                themeMode = draft.themeMode,
                                                dynamicColor = draft.dynamicColor,
                                                colorStyleEnabled = draft.colorStyleEnabled,
                                                bottomNavBarStyle = draft.bottomNavBarStyle,
                                                illustCompactCard = draft.illustCompactCard,
                                                waterfallColumnsPortrait = draft.waterfallColumnsPortrait,
                                                waterfallColumnsLandscape = draft.waterfallColumnsLandscape,
                                                markComplete = true,
                                            )
                                            if (languageChanged) recreate()
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Throwable) {
                                            pendingLanguageRecreate = false
                                            appearanceSetupErrorRes = OnboardingR.string.appearance_setup_save_failed
                                        } finally {
                                            savingAppearanceSetup = false
                                        }
                                    }
                                },
                                onSkip = {
                                    if (savingAppearanceSetup) return@AppearanceSetupScreen
                                    savingAppearanceSetup = true
                                    appearanceSetupErrorRes = null
                                    lifecycleScope.launch {
                                        try {
                                            userPreferences.setAppearanceSetupComplete(true)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Throwable) {
                                            appearanceSetupErrorRes = OnboardingR.string.appearance_setup_save_failed
                                        } finally {
                                            savingAppearanceSetup = false
                                        }
                                    }
                                },
                            )
                        }

                        StartupStage.READY -> {
                            // 不消费系统栏 insets，让 MainShell 底栏与阅读器等沉浸页自行处理
                            Scaffold(
                                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                            ) { padding ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(padding)
                                        .onPreviewKeyEvent { event ->
                                            if (!isAppLocked &&
                                                event.type == KeyEventType.KeyDown &&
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
                                            if (!isAppLocked &&
                                                event.type == KeyEventType.KeyDown &&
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
                                                        appearanceDraft = currentAppearanceDraft,
                                                        onApplyAppearanceSetup = { draft ->
                                                            userPreferences.applyAppearanceSetup(
                                                                appLanguage = draft.appLanguage,
                                                                themeMode = draft.themeMode,
                                                                dynamicColor = draft.dynamicColor,
                                                                colorStyleEnabled = draft.colorStyleEnabled,
                                                                bottomNavBarStyle = draft.bottomNavBarStyle,
                                                                illustCompactCard = draft.illustCompactCard,
                                                                waterfallColumnsPortrait = draft.waterfallColumnsPortrait,
                                                                waterfallColumnsLandscape = draft.waterfallColumnsLandscape,
                                                                markComplete = false,
                                                            )
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (!isAppLocked && commandPaletteOpen && isLoggedIn) {
                                        AppCommandPalette(
                                            navigator = navigator,
                                            onDownloads = ::openDownloadsRoute,
                                            onDismiss = { commandPaletteOpen = false },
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
                            if (!isAppLocked) {
                                updateRelease.value?.let { release ->
                                    UpdateReleaseDialog(
                                        release = release,
                                        currentVersion = installedVersion,
                                        fetchHistory = updateChecker::fetchHistory,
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
                        }
                        }
                    }
                }
                if (isAppLocked) {
                    androidx.activity.compose.BackHandler { moveTaskToBack(true) }
                }
                val lockMotion = MaterialTheme.motionScheme
                AnimatedVisibility(
                    visible = isAppLocked,
                    enter = fadeIn(lockMotion.fastEffectsSpec()),
                    exit = fadeOut(lockMotion.fastEffectsSpec()),
                ) {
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
        if (isAppLocked && event.keyCode != KeyEvent.KEYCODE_BACK) return true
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


