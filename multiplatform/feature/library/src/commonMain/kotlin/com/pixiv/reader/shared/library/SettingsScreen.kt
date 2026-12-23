package com.pixiv.reader.shared.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.*
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.feature.user.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun SettingsScreen(
    initial: String,
    allowSwitch: Boolean,
    fromLogin: Boolean = false,
    onOffline: (() -> Unit)? = null,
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
    var networkDraft by remember(initialNetwork) { mutableStateOf(initialNetwork) }
    val translations = app.catalog.translations
    val translationSettings by translations.settings.collectAsState()
    val values = remember(translationSettings) { translationSettings.copy(llmPresets = emptyList()) }
    var translationDraft by remember(values) { mutableStateOf(values) }
    var appearanceWizard by remember { mutableStateOf(false) }
    if (appearanceWizard) {
        AppearancePreferences(saved, onExit = { appearanceWizard = false })
        return
    }
    val unsaved = networkDraft != initialNetwork || translationDraft != values
    DesktopSettings(initial, allowSwitch, unsaved) { category, contentPadding ->
        if (category == MeSettingsCategory.NETWORK) {
            NetworkPanel(saved, fromLogin, onOffline, contentPadding, networkDraft) { networkDraft = it }
            return@DesktopSettings
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(contentPadding)) {
            when (category) {
                MeSettingsCategory.TRANSLATION -> MeTranslationSection(
                    settings = translationSettings,
                    draft = translationDraft,
                    onDraftChange = { translationDraft = it },
                    onSave = { value ->
                        translations.save(value)
                        translationDraft = translations.settings.value.copy(llmPresets = emptyList())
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
                            save { it.copy(seenTours = emptySet()) }
                            app.back()
                        }),
                        onOpenChangelog = { showChangelog = true },
                        onCheckUpdate = { link("$OPEN_SOURCE_URL/releases") },
                        onOpenDisclaimer = { app.navigate(Destination.Disclaimer) },
                        onOpenLink = link,
                    )
                }
                MeSettingsCategory.DESKTOP_WALLPAPER -> WallpaperPreferences(saved)
                MeSettingsCategory.STORAGE -> StoragePanel(saved)
                MeSettingsCategory.NETWORK -> Unit
            }
        }
    }
}
