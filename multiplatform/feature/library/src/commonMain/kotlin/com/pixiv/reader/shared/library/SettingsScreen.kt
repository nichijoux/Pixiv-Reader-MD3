package com.pixiv.reader.shared.library

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.*
import com.pixiv.reader.core.network.session.NetworkForm
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.feature.user.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

// 离开「我的」时桌面端会卸载标签页，含凭据的草稿只保留在当前会话内存中。
class SettingsDrafts {
    internal var network by mutableStateOf<NetworkForm?>(null)
    internal var translation by mutableStateOf<TranslationSettings?>(null)

    internal fun clear() {
        network = null
        translation = null
    }
}

@Composable
fun SettingsScreen(
    initial: String,
    allowSwitch: Boolean,
    fromLogin: Boolean = false,
    onOffline: (() -> Unit)? = null,
    onClosePane: (() -> Unit)? = null,
    drafts: SettingsDrafts = remember { SettingsDrafts() },
) {
    val app = LocalApp.current
    val saved by app.library.preferences.collectAsState()
    val account by app.accounts.state.collectAsState()
    var cookie by remember { mutableStateOf<Boolean?>(null) }
    cookie?.let { fanbox ->
        var value by remember { mutableStateOf("") }
        ConfirmDialog(title = if (fanbox) "FANBOX" else "pixiv", variant = ConfirmDialogVariant.NEUTRAL,
            onDismiss = { cookie = null }, confirmText = stringResource(Res.string.desktop_save),
            onConfirm = {
                cookie = null
                app.runTask { app.accounts.setWebCookie(value, fanbox); app.message(Res.string.network_saved) }
            }) {
            PixivTextField(value, { value = it }, Modifier.fillMaxWidth(), label = stringResource(Res.string.desktop_cookie),
                isPassword = true, supportingText = stringResource(Res.string.desktop_cookie_hint))
        }
    }
    fun save(transform: (Preferences) -> Preferences) {
        app.runTask { app.changePreferences(transform) }
    }
    if (initial == "blocked") {
        BlockedSettings(saved)
        return
    }
    val initialNetwork = saved.networkForm()
    val networkDraft = drafts.network ?: initialNetwork
    val translations = app.translations
    val translationSettings by translations.settings.collectAsState()
    val values = remember(translationSettings) { translationSettings.copy(llmPresets = emptyList()) }
    val translationDraft = drafts.translation ?: values
    var appearanceWizard by remember(initial) { mutableStateOf(false) }
    if (appearanceWizard) {
        AppearancePreferences(saved, onExit = { appearanceWizard = false })
        return
    }
    val unsaved = networkDraft != initialNetwork || translationDraft != values
    var selected by rememberSaveable(initial) { mutableStateOf(initial) }
    val active = MeSettingsCategory.parse(if (allowSwitch) selected else initial)
    val exit = onClosePane ?: app.back
    SettingsPage(
        activeCategory = active,
        allowCategorySwitch = allowSwitch,
        onSelect = { selected = it.routeValue },
        hasUnsavedDraft = unsaved,
        onDiscardDrafts = drafts::clear,
        onBack = exit,
        embedded = onClosePane != null,
        categories = desktopCategories,
    ) { category, requestExit ->
        when (category) {
            MeSettingsCategory.TRANSLATION -> MeTranslationSection(
                settings = translationSettings,
                draft = translationDraft,
                onDraftChange = { draft -> drafts.translation = draft.takeUnless { it == values } },
                onSave = { value ->
                    translations.save(value)
                    drafts.translation = null
                },
                onSavePreset = translations::savePreset,
                onDeletePreset = translations::deletePreset,
                onFetchModels = translations::listModels,
                onTest = translations::test,
            )
            MeSettingsCategory.APPEARANCE -> MeAppearanceSection(
                themeMode = saved.themeMode,
                dynamicColor = false,
                colorStyleEnabled = saved.colorful,
                bottomNavBarStyle = BottomNavBarStyle.from(saved.bottomNavBarStyle),
                fontScale = saved.scale,
                fontFollowsSystem = saved.useSystemFontScale,
                waterfallColumnsPortrait = saved.effectivePortraitColumns,
                waterfallColumnsLandscape = saved.columns,
                illustCompactCard = saved.compact,
                appLanguage = saved.language,
                switchingLanguage = false,
                onSetThemeMode = { mode -> save { it.copy(theme = mode.preferenceName) } },
                onSetDynamicColor = null,
                onSetColorStyleEnabled = { enabled -> save { it.copy(colorful = enabled) } },
                onSetBottomNavBarStyle = { style -> save { it.copy(bottomNavBarStyle = style.value) } },
                onSetFontScale = { scale -> save { it.copy(scale = scale) } },
                onSetFontFollowsSystem = { enabled -> save { it.copy(fontFollowsSystem = enabled) } },
                onSetWaterfallColumnsPortrait = { columns -> save { it.copy(portraitColumns = columns) } },
                onSetWaterfallColumnsLandscape = { columns -> save {
                    it.copy(columns = columns, portraitColumns = it.effectivePortraitColumns)
                } },
                onSetIllustCompactCard = { enabled -> save { it.copy(compact = enabled) } },
                onSetAppLanguage = { language, done ->
                    app.runTask { app.changePreferences { it.copy(language = language) }; done() }
                },
                onLanguageApplied = {},
                onOpenAppearanceSetup = { appearanceWizard = true },
                migrateFontScale = false,
            )
            MeSettingsCategory.BROWSE -> MeBrowseSection(
                novelDefaultTab = NovelDefaultTab.from(saved.novelDefaultTab),
                novelDefaultLanguage = NovelLanguageFilter.from(saved.novelDefaultLanguage),
                viewerOrientation = ViewerOrientation.from(saved.viewerOrientation),
                viewerVolumeKeyPaging = false,
                viewerTapPaging = saved.viewerTapPaging,
                thumbImageQuality = ThumbImageQuality.from(saved.thumbQuality),
                detailImageQuality = saved.detailQuality,
                defaultBookmarkPrivate = saved.privateFavorites,
                doubleTapBookmark = saved.doubleTapBookmark,
                followSortMode = FollowSortMode.from(saved.followSortMode),
                clipboardLinkPrompt = saved.clipboardLinkPrompt,
                onSetNovelDefaultTab = { tab -> save { it.copy(novelDefaultTab = tab.value) } },
                onSetNovelDefaultLanguage = { option -> save { it.copy(novelDefaultLanguage = option.value) } },
                onSetViewerOrientation = { mode -> save { it.copy(viewerOrientation = mode.value) } },
                onSetViewerVolumeKeyPaging = null,
                onSetViewerTapPaging = { enabled -> save { it.copy(viewerTapPaging = enabled) } },
                onSetThumbImageQuality = { quality -> save { it.copy(thumbQuality = quality.value) } },
                onSetDetailImageQuality = { quality -> save { it.copy(
                    originalQuality = quality == DetailImageQuality.ORIGINAL,
                    originalWifiOnly = quality == DetailImageQuality.ORIGINAL_WIFI,
                ) } },
                onSetDefaultBookmarkPrivate = { enabled -> save { it.copy(privateFavorites = enabled) } },
                onSetDoubleTapBookmark = { enabled -> save { it.copy(doubleTapBookmark = enabled) } },
                onSetFollowSortMode = { mode -> save { it.copy(followSortMode = mode.value) } },
                onSetClipboardLinkPrompt = { enabled -> save { it.copy(clipboardLinkPrompt = enabled) } },
            )
            MeSettingsCategory.PRIVACY -> {
                MePrivacySection(
                    hideR18 = saved.hideAdult, hideAi = saved.hideAi,
                    appLockEnabled = false, privacyScreenEnabled = false,
                    onSetHideR18 = { hide -> save { it.copy(hideAdult = hide) } },
                    onSetHideAi = { hide -> save { it.copy(hideAi = hide) } },
                    onSetAppLockEnabled = null, onSetPrivacyScreenEnabled = null,
                    onOpenBlocked = { app.navigate(Destination.Settings("blocked")) },
                )
                if (account.active != null) {
                    SectionSpacer()
                    MeGroupCard {
                        for (web in listOf("pixiv", "FANBOX")) {
                            MeRow(Icons.Filled.Cookie, "$web · ${stringResource(Res.string.desktop_cookie)}",
                                trailing = { MeArrowTrailing() }, onClick = { cookie = web == "FANBOX" })
                        }
                    }
                }
            }
            MeSettingsCategory.ABOUT -> {
                var showChangelog by remember { mutableStateOf(false) }
                if (showChangelog) {
                    val history by produceState<com.pixiv.reader.core.network.update.ReleaseArchive?>(null) {
                        value = app.actions.changelog()
                    }
                    MeChangelogDialog(history) { showChangelog = false }
                }
                val link: (String) -> Unit = { url -> app.runTask { app.actions.openLink(url) } }
                AboutLayout(
                    versionName = app.actions.version,
                    appIcon = tabletAppIcon(),
                    onReplayTour = if (account.active == null) null else ({
                        requestExit {
                            save { it.copy(seenTours = Tour.replay(it.seenTours)) }
                            exit()
                        }
                    }),
                    onOpenChangelog = { showChangelog = true },
                    onCheckUpdate = { link("$OPEN_SOURCE_URL/releases") },
                    onOpenDisclaimer = { app.navigate(Destination.Disclaimer) },
                    onOpenLink = link,
                )
            }
            MeSettingsCategory.DESKTOP_WALLPAPER -> WallpaperPreferences(saved)
            MeSettingsCategory.STORAGE -> StoragePanel(saved)
            MeSettingsCategory.NETWORK -> NetworkPanel(saved, fromLogin, onOffline, networkDraft) { draft ->
                drafts.network = draft.takeUnless { it == app.library.preferences.value.networkForm() }
            }
        }
    }
}
