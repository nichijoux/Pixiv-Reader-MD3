package com.pixiv.reader.shared.app

import com.pixiv.reader.shared.browse.DesktopCardHost
import com.pixiv.reader.core.common.config.Tour
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationStack
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.grid.LocalOnCompactCardChange
import com.pixiv.reader.core.ui.component.text.CaptionTranslation
import com.pixiv.reader.core.ui.component.text.LocalTextTranslator
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.onboarding.ui.DisclaimerMode
import com.pixiv.reader.feature.onboarding.ui.DisclaimerScreen
import com.pixiv.reader.feature.onboarding.ui.StartupFlow
import com.pixiv.reader.feature.onboarding.ui.ReaderEnvironment
import com.pixiv.reader.feature.onboarding.ui.DesktopAppearance
import com.pixiv.reader.feature.onboarding.ui.appearanceDraft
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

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
    val owner = session.navigationOwner
    val settings = remember(prefs) { prefs.settings }
    val notices = key(owner) { rememberNotificationHostState() }
    ReaderEnvironment(settings, DesktopAppearance, systemDark) {
        CompositionLocalProvider(
            LocalBackStack provides backStack,
            LocalArtwork provides services.artwork,
        ) {
            Surface(Modifier.fillMaxSize()) {
                val accepted by services.consent.accepted.collectAsState()
                val appearanceReady by services.library.appearanceReady.collectAsState()
                StartupFlow(
                    stage = StartupStage.from(accepted, resolveInitialAppearanceSetupComplete(
                        stored = appearanceReady.takeIf { it },
                        onboardingComplete = false,
                        activeUid = owner.uid,
                    )),
                    scope = rememberCoroutineScope(),
                    onAccept = services.consent::accept,
                    onDecline = onDecline,
                    appearance = settings.appearanceDraft(),
                    onSaveAppearance = { draft ->
                        services.library.finishAppearance(draft?.themeMode?.preferenceName, draft?.appLanguage)
                    },
                ) {
                    key(owner, services.library) {
                        val scope = rememberCoroutineScope()
                        val holder = rememberSaveableStateHolder()
                        val profileDrafts = remember { SettingsDrafts() }
                        val nav = navigation ?: remember { ReaderNavigation(owner.signedIn) }
                        val back: () -> Unit = { nav.pop()?.let { holder.removeState(it) } }
                        val app = remember(services, nav) {
                            AppUi(services.accounts, services.library, services.catalog, services.downloads,
                                services.actions, { target ->
                                    nav.push(target)?.let { holder.removeState(it) }
                                }, back,
                                { notice -> scope.launch {
                                    notices.show(notice) { id, args ->
                                        if (args.isEmpty()) getString(id) else getString(id, *args.toTypedArray())
                                    }
                                } }, scope)
                        }
                        BackHandler(nav.stack.isNotEmpty() || nav.main.tab != MainTab.HOME || nav.offline) { back() }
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
                                        event == "search" -> app.search()
                                        event == "open" -> app.runTask { app.actions.chooseDocument()?.let(app.navigate) }
                                        event == "settings" -> app.navigate(Destination.Settings())
                                        event == "back" -> backStack.back()
                                        event.startsWith("pixiv://account/login") ->
                                            app.completeAuthorization(event)
                                        event.startsWith("pixiv://") -> app.actions.resolveLink(event)?.let(app.navigate)
                                    }
                                }
                            }
                            val top = nav.stack.lastOrNull()
                            ClipboardPrompt(top?.target, enabled = prefs.clipboardLinkPrompt && owner.signedIn)
                            val login = owner.loginRequired(nav.offline)
                            val search = top?.listing?.takeIf { it.isDiscover }
                            DesktopCardHost(top?.position ?: nav.tab) {
                                if (top == null && login) {
                                    LoginScreen(onNetwork = app::openNetwork)
                                } else if (top == null || search != null) {
                                    ReaderShell(
                                        navigation = nav.main,
                                        showTour = Tour.MAIN.visible(prefs.seenTours, owner.signedIn),
                                        onFinishTour = { app.completeTour(Tour.MAIN) },
                                        onLeaveSearch = { while (nav.stack.isNotEmpty()) back() },
                                        onReselect = { tab -> scope.launch { nav.listing(tab)?.reselect() } },
                                    ) {
                                        holder.SaveableStateProvider(top?.position ?: nav.tab) {
                                            val listing = search ?: nav.listing()
                                            if (listing == null) Profile(nav.main.reselectKey(MainTab.ME), profileDrafts)
                                            else BrowserScreen(listing, nav.main.tab.takeIf { search == null })
                                        }
                                    }
                                } else holder.SaveableStateProvider(top.position) {
                                    when (val target = top.target) {
                                        is Destination.Listing -> BrowserScreen(requireNotNull(top.listing))
                                        is Destination.Detail -> WorkDetail(target.work, back)
                                        is Destination.Reader -> ReaderScreen(target, services.books, services.fonts, scope)
                                        is Destination.Viewer -> Viewer(target, if (nav.stack.size == 1) nav.listing()
                                            else nav.stack.getOrNull(nav.stack.lastIndex - 1)?.listing)
                                        is Destination.Settings -> SettingsScreen(
                                            initial = target.section,
                                            allowSwitch = !login,
                                            fromLogin = nav.stack.getOrNull(nav.stack.lastIndex - 1)?.target == Destination.AddAccount || login,
                                            onOffline = if (!login) null else ({
                                                back()
                                                nav.offline = true
                                            }),
                                        )
                                        Destination.Downloads -> DownloadScreen { entry, badge, format, open ->
                                            DownloadWorkCard(entry, badge, format, open)
                                        }
                                        Destination.Disclaimer -> DisclaimerScreen(DisclaimerMode.READ_ONLY, onBack = back)
                                        Destination.ReverseSearch -> ReverseSearch()
                                        Destination.AddAccount -> LoginScreen(app::openNetwork, back)
                                    }
                                }
                            }
                            if (nav.palette) Commands(owner.signedIn) { nav.palette = false }
                        }
                    }
                    NotificationStack(notices, Modifier.fillMaxSize().padding(Spacing.lg))
                }
            }
        }
    }
}

private fun AppUi.captionTranslation() = CaptionTranslation(catalog.translations, connectionCheck()) { url ->
    runTask { actions.openLink(url) }
}
