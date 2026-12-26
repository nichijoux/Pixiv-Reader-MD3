package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.shared.design.LocalDeviceSettings
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.design.LocalReaderTours
import com.pixiv.reader.feature.user.state.StorageSession
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot as SettingsChange
import com.pixiv.reader.core.datastore.SettingsSnapshot
import com.pixiv.reader.core.network.session.NetworkForm
import com.pixiv.reader.core.network.session.NetworkProbeResult
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.update.ReleaseArchive
import com.pixiv.reader.feature.user.state.SettingsDrafts
import com.pixiv.reader.feature.user.state.SettingsEditor
import com.pixiv.reader.shared.Translations
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun MeSettingsPage(
    initial: MeSettingsCategory,
    allowCategorySwitch: Boolean,
    embedded: Boolean,
    pages: PageActions,
    editor: SettingsEditor,
    drafts: SettingsDrafts,
    network: NetworkForm,
    saveNetwork: suspend (NetworkForm) -> Unit,
    probe: suspend (NetworkForm) -> List<NetworkProbeResult>,
    translations: Translations,
    translationSettings: TranslationSettings,
    onBack: () -> Unit,
    onOpenAppearanceSetup: () -> Unit,
    onReplayTour: (() -> Unit)?,
    version: String,
    appIcon: @Composable () -> Painter?,
    changelog: @Composable () -> ReleaseArchive?,
    onOpenLink: (String) -> Unit,
    onCheckUpdate: () -> Unit,
    wallpaper: @Composable () -> Unit,
    storage: @Composable () -> Unit,
    onLanguageApplied: () -> Unit = {},
    supportsDynamicColor: Boolean = false,
    supportsVolumePaging: Boolean = false,
    setAppLock: ((Boolean) -> Unit)? = null,
    setPrivacyScreen: ((Boolean) -> Unit)? = null,
    updateSettings: @Composable () -> Unit = {},
    privacyExtras: @Composable () -> Unit = {},
    networkPanel: @Composable (exit: (() -> Unit) -> Unit, form: @Composable () -> Unit) -> Unit = { _, form -> form() },
    notifications: @Composable (Modifier) -> Unit = {},
) {
    var selected by rememberSaveable(initial.routeValue) { mutableStateOf(initial.routeValue) }
    var showChangelog by rememberSaveable { mutableStateOf(false) }
    val device = LocalDeviceSettings.current
    val settings = device.values
    val tours = LocalReaderTours.current
    val display = settings.display
    SettingsPage(
        activeCategory = if (allowCategorySwitch) MeSettingsCategory.parse(selected) else initial,
        allowCategorySwitch = allowCategorySwitch,
        onSelect = { selected = it.routeValue },
        hasUnsavedDraft = drafts.hasChanges(network, translationSettings),
        onDiscardDrafts = drafts::clear,
        onBack = onBack,
        embedded = embedded,
        notifications = notifications,
    ) { category, requestExit ->
        when (category) {
            MeSettingsCategory.TRANSLATION -> MeTranslationSection(
                settings = translationSettings,
                draft = drafts.translation ?: translationSettings.form(),
                onDraftChange = { drafts.editTranslation(it, translationSettings) },
                onSave = { value ->
                    translations.save(value)
                    drafts.translationSaved(value)
                },
                onSavePreset = translations::savePreset,
                onDeletePreset = translations::deletePreset,
                onFetchModels = translations::listModels,
                onTest = translations::test,
            )
            MeSettingsCategory.NETWORK -> networkPanel(requestExit) {
                MeNetworkLayout(
                    initial = network,
                    draft = drafts.network ?: network,
                    onDraftChange = { drafts.editNetwork(it, network) },
                    save = { value ->
                        saveNetwork(value)
                        drafts.networkSaved(value)
                    },
                    probe = probe,
                )
            }
            MeSettingsCategory.APPEARANCE -> MeAppearanceSection(
                themeMode = settings.theme,
                dynamicColor = settings.dynamicColor,
                colorStyleEnabled = settings.colorful,
                bottomNavBarStyle = settings.navigation,
                fontScale = settings.fontScale,
                fontFollowsSystem = settings.followSystem,
                waterfallColumnsPortrait = display.portraitColumns,
                waterfallColumnsLandscape = display.landscapeColumns,
                illustCompactCard = display.compactCard,
                appLanguage = settings.language,
                switchingLanguage = editor.switchingLanguage,
                onSetThemeMode = { editor.save(SettingsChange(themeMode = it.value)) },
                onSetDynamicColor = if (supportsDynamicColor) ({ editor.save(SettingsChange(dynamicColor = it)) }) else null,
                onSetColorStyleEnabled = { editor.save(SettingsChange(colorStyleEnabled = it)) },
                onSetBottomNavBarStyle = { editor.save(SettingsChange(bottomNavBarStyle = it.value)) },
                onSetFontScale = { editor.save(SettingsChange(appFontScale = it)) },
                onSetFontFollowsSystem = { editor.save(SettingsChange(appFontFollowsSystem = it)) },
                onSetWaterfallColumnsPortrait = { editor.save(SettingsChange(waterfallColumnsPortrait = it)) },
                onSetWaterfallColumnsLandscape = { editor.save(SettingsChange(waterfallColumnsLandscape = it)) },
                onSetIllustCompactCard = { editor.save(SettingsChange(illustCompactCard = it)) },
                onSetAppLanguage = editor::setLanguage,
                onLanguageApplied = onLanguageApplied,
                onOpenAppearanceSetup = onOpenAppearanceSetup,
            )
            MeSettingsCategory.BROWSE -> MeBrowseSection(settings, editor, supportsVolumePaging)
            MeSettingsCategory.PRIVACY -> {
                MePrivacySection(
                    hideR18 = settings.hideAdult,
                    hideAi = settings.hideAi,
                    appLockEnabled = device.appLockEnabled,
                    privacyScreenEnabled = device.privacyScreenEnabled,
                    onSetHideR18 = { editor.save(SettingsChange(hideR18 = it)) },
                    onSetHideAi = { editor.save(SettingsChange(hideAi = it)) },
                    onSetAppLockEnabled = setAppLock,
                    onSetPrivacyScreenEnabled = setPrivacyScreen,
                    onOpenBlocked = pages::openBlocked,
                )
                privacyExtras()
            }
            MeSettingsCategory.DESKTOP_WALLPAPER -> wallpaper()
            MeSettingsCategory.STORAGE -> storage()
            MeSettingsCategory.ABOUT -> AboutLayout(
                versionName = version,
                appIcon = appIcon(),
                onReplayTour = onReplayTour?.let { finish ->
                    {
                        requestExit {
                            tours.replay()
                            finish()
                        }
                    }
                },
                onOpenChangelog = { showChangelog = true },
                onCheckUpdate = onCheckUpdate,
                onOpenDisclaimer = pages::openDisclaimer,
                onOpenLink = onOpenLink,
                updateSettings = updateSettings,
            )
        }
    }
    if (showChangelog) MeChangelogDialog(changelog()) { showChangelog = false }
}

// 仅手机列表构建摘要。宽屏分类栏不订阅额外状态，也不为摘要扫描缓存。
@Composable
fun settingsSummary(
    category: MeSettingsCategory,
    version: String,
    translation: @Composable () -> TranslationSettings,
    storage: StorageSession,
    directory: @Composable (String) -> String,
    wallpaperOff: @Composable (SettingsSnapshot) -> String,
): String {
    val device = LocalDeviceSettings.current
    val settings = device.values
    return when (category) {
        MeSettingsCategory.APPEARANCE -> appearanceSummary(settings.theme, settings.language)
        MeSettingsCategory.BROWSE -> browseSummary(settings.orientation, settings.followSort)
        MeSettingsCategory.NETWORK -> stringResource(Res.string.network_summary)
        MeSettingsCategory.TRANSLATION -> translationSettingsSummary(translation())
        MeSettingsCategory.PRIVACY -> privacySummary(settings.hideAdult, settings.hideAi, device.appLockEnabled, device.privacyScreenEnabled)
        MeSettingsCategory.DESKTOP_WALLPAPER ->
            if (settings.wallpaperEnabled) wallpaperSummary(settings.wallpaperInterval) else wallpaperOff(settings)
        MeSettingsCategory.STORAGE -> storageSummary(storage.cacheBytes.collectAsState().value, directory(device.novelExportDir))
        MeSettingsCategory.ABOUT -> stringResource(Res.string.me_settings_about_summary, version)
    }
}
