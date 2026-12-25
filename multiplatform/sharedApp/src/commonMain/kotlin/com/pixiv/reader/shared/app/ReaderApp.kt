package com.pixiv.reader.shared.app

import com.pixiv.reader.core.common.config.Tour
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import com.pixiv.reader.core.common.config.AppFontScale
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.toNotificationType
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.grid.LocalOnCompactCardChange
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.component.text.CaptionTranslation
import com.pixiv.reader.core.ui.component.text.LocalTextTranslator
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.onboarding.ui.AppTourHost
import com.pixiv.reader.feature.onboarding.ui.DisclaimerMode
import com.pixiv.reader.feature.onboarding.ui.DisclaimerScreen
import com.pixiv.reader.feature.onboarding.ui.StartupFlow
import com.pixiv.reader.core.common.config.StartupStage
import com.pixiv.reader.core.common.config.resolveInitialAppearanceSetupComplete
import com.pixiv.reader.feature.reader.ui.ReaderScreen
import com.pixiv.reader.feature.user.state.SettingsDrafts
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.browse.BrowserScreen
import com.pixiv.reader.shared.browse.DownloadWorkCard
import com.pixiv.reader.shared.browse.ReverseSearch
import com.pixiv.reader.shared.browse.Viewer
import com.pixiv.reader.shared.browse.WorkDetail
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.library.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

class AppServices(
    val accounts: Accounts,
    val library: Library,
    val catalog: Catalog,
    val downloads: Downloads,
    val actions: PlatformActions,
    val books: BookSource,
    val artwork: ArtworkLoader,
    val consent: FirstRunConsent,
    val fonts: ReaderFonts? = actions as? ReaderFonts,
)

@Composable
fun ReaderApp(
    services: AppServices,
    backStack: BackStack,
    events: Flow<String>,
    systemDark: Boolean,
    navigation: ReaderNavigation? = null,
    onDecline: () -> Unit,
) {
    val session by services.accounts.state.collectAsState()
    val prefs by services.library.preferences.collectAsState()
    val dark = prefs.themeMode.isDark(systemDark)
    val fontScale = AppFontScale.overrideOrNull(prefs.scale, prefs.useSystemFontScale)
    val density = LocalDensity.current
    val notices = key(session.generation) { rememberNotificationHostState() }
    val messages = rememberCoroutineScope()
    PixivReaderTheme(darkTheme = dark) {
        CompositionLocalProvider(
            LocalBackStack provides backStack,
            LocalColorStyleEnabled provides prefs.colorful,
            LocalArtwork provides services.artwork,
            LocalBottomNavBarStyle provides BottomNavBarStyle.from(prefs.bottomNavBarStyle),
            LocalDensity provides (if (fontScale == null) density else Density(density.density, fontScale)),
        ) {
            Surface(Modifier.fillMaxSize()) {
                val accepted by services.consent.accepted.collectAsState()
                val appearanceReady by services.library.appearanceReady.collectAsState()
                StartupFlow(
                    stage = StartupStage.from(accepted, resolveInitialAppearanceSetupComplete(
                        stored = appearanceReady.takeIf { it },
                        onboardingComplete = false,
                        activeUid = session.active?.uid ?: 0L,
                    )),
                    disclaimer = {
                        var saving by remember { mutableStateOf(false) }
                        var failed by remember { mutableStateOf(false) }
                        DisclaimerScreen(DisclaimerMode.REQUIRED,
                            saving = saving,
                            errorMessage = if (failed) stringResource(Res.string.disclaimer_save_failed) else null,
                            onDecline = onDecline,
                            onAccept = {
                                if (!saving) {
                                    saving = true
                                    failed = false
                                    messages.launch {
                                        try {
                                            services.consent.accept()
                                        } catch (e: CancellationException) { throw e } catch (_: Exception) {
                                            failed = true
                                        } finally { saving = false }
                                    }
                                }
                            },
                        )
                    },
                    appearance = { FirstAppearance(services.library, prefs) },
                ) {
                    key(session.generation, services.library) {
                        val scope = rememberCoroutineScope()
                        val holder = rememberSaveableStateHolder()
                        val profileDrafts = remember { SettingsDrafts() }
                        val nav = navigation ?: remember { ReaderNavigation(session.active != null) }
                        val back: () -> Unit = { nav.pop()?.let { holder.removeState(it) } }
                        val app = remember(services, nav) {
                            AppUi(services.accounts, services.library, services.catalog, services.downloads,
                                services.actions, { target ->
                                    nav.push(target)?.let { holder.removeState(it) }
                                }, back,
                                { notice -> scope.launch {
                                    notices.show(getString(notice.text), notice.type.toNotificationType())
                                } }, scope)
                        }
                        BackHandler(nav.stack.isNotEmpty() || nav.tab != "home_tab" || nav.offline) { back() }
                        val window = LocalWindowInfo.current
                        val unmetered by produceState(false, app.actions, prefs.originalWifiOnly, session.connectionVersion) {
                            value = false
                            if (prefs.originalWifiOnly) snapshotFlow { window.isWindowFocused }.collectLatest { focused ->
                                if (focused) value = app.actions.isUnmetered()
                            }
                        }
                        val display = remember(prefs, unmetered) { prefs.imageDisplay(unmetered) }
                        val setCompact: (Boolean) -> Unit = remember(app) {
                            { compact -> app.runTask { app.changePreferences { it.copy(compact = compact) } } }
                        }
                        CompositionLocalProvider(
                            LocalApp provides app,
                            LocalTextTranslator provides remember(app, session.connectionVersion) { app.captionTranslation() },
                            LocalWallpaperRotation provides rememberWallpaperRotation(app, services.artwork, prefs),
                            LocalNotificationHostState provides notices,
                            LocalIllustDisplayConfig provides display,
                            LocalOnCompactCardChange provides setCompact,
                        ) {
                            LaunchedEffect(app, events) {
                                events.collect { event ->
                                    when {
                                        event == "palette" -> nav.palette = true
                                        event == "search" -> nav.push(Destination.Listing(Query(Feed.SEARCH)))
                                        event == "open" -> app.runTask { app.actions.chooseDocument()?.let(nav::push) }
                                        event == "settings" -> nav.push(Destination.Settings())
                                        event == "back" -> backStack.back()
                                        event.startsWith("pixiv://account/login") ->
                                            app.signIn { app.accounts.completeAuthorization(event) }
                                        event.startsWith("pixiv://") -> app.actions.resolveLink(event)?.let(app.navigate)
                                    }
                                }
                            }
                            val top = nav.stack.lastOrNull()
                            ClipboardPrompt(top?.target, enabled = prefs.clipboardLinkPrompt && session.active != null)
                            if (top == null) {
                                if (session.active == null && !nav.offline) {
                                    LoginScreen(onNetwork = { nav.push(Destination.Settings("network")) })
                                } else {
                                    AppTourHost(active = Tour.MAIN.visible(prefs.seenTours, session.active != null),
                                        onFinish = { app.completeTour(Tour.MAIN) }, onRequireTab = { nav.tab = it }) {
                                        TabletScaffold(nav.tab, onSelect = { target ->
                                            when {
                                                target != nav.tab -> nav.tab = target
                                                target == "me_tab" -> nav.profileReselect++
                                                else -> scope.launch { nav.tabs[target]?.reselect() }
                                            }
                                        }) {
                                            holder.SaveableStateProvider(nav.tab) {
                                                val listing = nav.tabs[nav.tab]
                                                if (listing == null) Profile(nav.profileReselect, profileDrafts)
                                                else BrowserScreen(listing, nav.tab)
                                            }
                                        }
                                    }
                                }
                            } else holder.SaveableStateProvider(top.position) {
                                when (val target = top.target) {
                                    is Destination.Listing -> {
                                        val listing = requireNotNull(top.listing)
                                        if (listing.isDiscover) {
                                            TabletScaffold("discover_tab", onSelect = { tab ->
                                                while (nav.stack.isNotEmpty()) back()
                                                nav.tab = tab
                                            }) { BrowserScreen(listing) }
                                        } else BrowserScreen(listing)
                                    }
                                    is Destination.Detail -> WorkDetail(target.work, back)
                                    is Destination.Reader -> ReaderScreen(target, services.books, services.fonts, scope)
                                    is Destination.Viewer -> Viewer(target, if (nav.stack.size == 1) nav.tabs[nav.tab]
                                        else nav.stack.getOrNull(nav.stack.lastIndex - 1)?.listing)
                                    is Destination.Settings -> SettingsScreen(
                                        initial = target.section,
                                        allowSwitch = session.active != null || nav.offline,
                                        fromLogin = nav.stack.getOrNull(nav.stack.lastIndex - 1)?.target == Destination.AddAccount ||
                                            (session.active == null && !nav.offline),
                                        onOffline = if (session.active != null || nav.offline) null else ({
                                            back()
                                            nav.offline = true
                                        }),
                                    )
                                    Destination.Downloads -> DownloadScreen { entry, badge, format, open ->
                                        DownloadWorkCard(entry, badge, format, open)
                                    }
                                    Destination.Disclaimer -> DisclaimerScreen(DisclaimerMode.READ_ONLY, onBack = back)
                                    Destination.ReverseSearch -> ReverseSearch()
                                    Destination.AddAccount -> LoginScreen({ nav.push(Destination.Settings("network")) }, back)
                                }
                            }
                            if (nav.palette) Commands(session.active != null) { nav.palette = false }
                        }
                    }
                    NotificationHost(notices, Modifier.fillMaxSize().padding(Spacing.lg))
                }
            }
        }
    }
}

private fun AppUi.captionTranslation(): CaptionTranslation {
    val translations = catalog.translations
    return CaptionTranslation(
        settings = translations.settings,
        language = translations::language,
        endpointHost = translations::host,
        current = connectionCheck(),
        translate = { text, approved, language -> translations.translate(text, language, approved) },
        openBrowser = { text, language -> runTask { actions.openLink(translations.browserUrl(text, language)) } },
    )
}
