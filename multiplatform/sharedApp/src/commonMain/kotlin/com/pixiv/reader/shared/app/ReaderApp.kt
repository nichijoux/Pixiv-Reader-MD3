package com.pixiv.reader.shared.app

import com.pixiv.reader.core.datastore.DeviceSettings
import com.pixiv.reader.shared.browse.DesktopCardHost
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationStack
import com.pixiv.reader.core.ui.component.text.CaptionTranslation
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
    val preferences = key(services.library) { services.library.preferences.collectAsState() }
    val owner = session.navigationOwner
    val device by remember(preferences) {
        derivedStateOf {
            val prefs = preferences.value
            DeviceSettings(prefs.settings, novelExportDir = prefs.outputFolder, local = prefs.localFilters())
        }
    }
    val wifiOnly by remember(preferences) { derivedStateOf { preferences.value.originalWifiOnly } }
    val tours by remember(preferences) { derivedStateOf { preferences.value.seenTours } }
    val settings = device.values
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
                        val unmetered by produceState(false, app.actions, wifiOnly, session.connectionVersion) {
                            value = false
                            if (wifiOnly) snapshotFlow { window.isWindowFocused }.collectLatest { focused ->
                                if (focused) value = app.actions.isUnmetered()
                            }
                        }
                        CompositionLocalProvider(
                            LocalApp provides app,
                            LocalWallpaperRotation provides rememberWallpaperRotation(app, services.artwork, settings),
                        ) {
                            ReaderContent(
                                owner, app, device, unmetered, notices,
                                translator = remember(app, session.connectionVersion) { app.captionTranslation() },
                                scope = scope,
                                saveSettings = { change -> app.changePreferences { it.withSettings(change) } },
                                saveFailed = { app.failure(it) },
                                accountFlags = services.library.accountFlags,
                                seenTours = tours,
                                editTours = { change ->
                                    app.runTask { app.changePreferences { it.copy(seenTours = change(it.seenTours)) } }
                                },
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
                                ClipboardPrompt(
                                    owner, settings.clipboardPrompt, notices,
                                    current = {
                                        app.library.preferences.value.clipboardLinkPrompt &&
                                            app.accounts.state.value.navigationOwner == owner
                                    },
                                    read = app.actions::clipboardLink, screen = { top?.target }, open = app.navigate,
                                    resolve = { id, args ->
                                        if (args.isEmpty()) getString(id) else getString(id, *args.toTypedArray())
                                    },
                                )
                                val login = owner.loginRequired(nav.offline)
                                val search = top?.listing?.takeIf { it.isDiscover }
                                DesktopCardHost(top?.position ?: nav.tab) {
                                    if (top == null && login) {
                                        LoginScreen(onNetwork = app::openNetwork)
                                    } else if (top == null || search != null) {
                                        ReaderShell(
                                            navigation = nav.main,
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
                                            is Destination.Viewer -> Viewer(target, remember(top) { nav.viewerListing(target) })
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
