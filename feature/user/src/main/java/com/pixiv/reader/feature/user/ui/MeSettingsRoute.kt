package com.pixiv.reader.feature.user.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.security.DeviceAuthSupport
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.common.ui.classifyWindowWidth
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.UpdateReleaseDialog
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.MeViewModel
import kotlinx.coroutines.launch

enum class MeSettingsCategory(
    val routeValue: String,
    @param:StringRes val titleRes: Int,
    internal val icon: ImageVector,
    internal val accent: Color,
) {
    APPEARANCE("appearance", R.string.me_settings_appearance_title, Icons.Filled.Palette, SettingAccentViolet),
    BROWSE("browse", R.string.me_settings_browse_title, Icons.Filled.Tune, SettingAccentBlue),
    TRANSLATION("translation", R.string.me_settings_translation_title, Icons.Filled.Translate, SettingAccentAmber),
    NETWORK("network", R.string.network_title, Icons.Filled.Language, SettingAccentTeal),
    PRIVACY("privacy", R.string.me_settings_privacy_title, Icons.Filled.Shield, SettingAccentPink),
    DESKTOP_WALLPAPER("desktop_wallpaper", R.string.me_settings_desktop_wallpaper_title, Icons.Filled.Wallpaper, SettingAccentOrange),
    STORAGE("storage", R.string.me_settings_storage_title, Icons.Filled.FolderCopy, SettingAccentTeal),
    ABOUT("about", R.string.me_settings_about_title, Icons.Filled.Info, SettingAccentGreen);

    companion object {
        fun parse(raw: String?): MeSettingsCategory =
            entries.firstOrNull { it.routeValue == raw } ?: APPEARANCE
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeSettingsRoute(
    category: MeSettingsCategory,
    onBack: () -> Unit,
    onReplayTour: () -> Unit = {},
    onApplyWallpaperNow: () -> Unit = {},
    onOpenBlocked: (() -> Unit)? = null,
    onOpenDisclaimer: () -> Unit = {},
    onOpenAppearanceSetup: () -> Unit = {},
    allowCategorySwitch: Boolean = false,
    viewModel: MeViewModel = hiltViewModel(),
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val dynamicColor by viewModel.dynamicColor.collectAsStateWithLifecycle()
    val colorStyleEnabled by viewModel.colorStyleEnabled.collectAsStateWithLifecycle()
    val bottomNavBarStyle by viewModel.bottomNavBarStyle.collectAsStateWithLifecycle()
    val fontScale by viewModel.appFontScale.collectAsStateWithLifecycle()
    val fontFollowsSystem by viewModel.appFontFollowsSystem.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val autoUpdate by viewModel.autoUpdate.collectAsStateWithLifecycle()
    val updateChannel by viewModel.updateChannel.collectAsStateWithLifecycle()
    val novelDefaultTab by viewModel.novelDefaultTab.collectAsStateWithLifecycle()
    val novelDefaultLanguage by viewModel.novelDefaultLanguage.collectAsStateWithLifecycle()
    val viewerOrientation by viewModel.viewerOrientation.collectAsStateWithLifecycle()
    val viewerVolumeKeyPaging by viewModel.viewerVolumeKeyPaging.collectAsStateWithLifecycle()
    val viewerTapPaging by viewModel.viewerTapPaging.collectAsStateWithLifecycle()
    val updateRelease by viewModel.updateDialog.collectAsStateWithLifecycle()
    val updateDownloadState by viewModel.updateDownloadState.collectAsStateWithLifecycle()
    val followSortMode by viewModel.followSortMode.collectAsStateWithLifecycle()
    val cacheSize by viewModel.cacheSize.collectAsStateWithLifecycle()
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val storageRefreshing by viewModel.storageRefreshing.collectAsStateWithLifecycle()
    val novelFileNameTemplate by viewModel.novelFileNameTemplate.collectAsStateWithLifecycle()
    val novelFileNameTemplateSeries by viewModel.novelFileNameTemplateSeries.collectAsStateWithLifecycle()
    val novelExportDir by viewModel.novelExportDir.collectAsStateWithLifecycle()
    val clipboardLinkPrompt by viewModel.clipboardLinkPrompt.collectAsStateWithLifecycle()
    val hideR18 by viewModel.hideR18.collectAsStateWithLifecycle()
    val hideAi by viewModel.hideAi.collectAsStateWithLifecycle()
    val defaultBookmarkPrivate by viewModel.defaultBookmarkPrivate.collectAsStateWithLifecycle()
    val doubleTapBookmark by viewModel.doubleTapBookmark.collectAsStateWithLifecycle()
    val appLockEnabled by viewModel.appLockEnabled.collectAsStateWithLifecycle()
    val privacyScreenEnabled by viewModel.privacyScreenEnabled.collectAsStateWithLifecycle()
    val illustFolderByAuthor by viewModel.illustFolderByAuthor.collectAsStateWithLifecycle()
    val illustFileNameTemplate by viewModel.illustFileNameTemplate.collectAsStateWithLifecycle()
    val waterfallColumnsPortrait by viewModel.waterfallColumnsPortrait.collectAsStateWithLifecycle()
    val waterfallColumnsLandscape by viewModel.waterfallColumnsLandscape.collectAsStateWithLifecycle()
    val illustCompactCard by viewModel.illustCompactCard.collectAsStateWithLifecycle()
    val thumbImageQuality by viewModel.thumbImageQuality.collectAsStateWithLifecycle()
    val detailImageQuality by viewModel.detailImageQuality.collectAsStateWithLifecycle()
    val imageCacheLimit by viewModel.imageCacheLimit.collectAsStateWithLifecycle()
    val backupBusy by viewModel.backupBusy.collectAsStateWithLifecycle()
    val widgetSource by viewModel.widgetSource.collectAsStateWithLifecycle()
    val widgetShowInfo by viewModel.widgetShowInfo.collectAsStateWithLifecycle()
    val autoWallpaperEnabled by viewModel.autoWallpaperEnabled.collectAsStateWithLifecycle()
    val autoWallpaperSource by viewModel.autoWallpaperSource.collectAsStateWithLifecycle()
    val autoWallpaperTarget by viewModel.autoWallpaperTarget.collectAsStateWithLifecycle()
    val autoWallpaperInterval by viewModel.autoWallpaperInterval.collectAsStateWithLifecycle()
    val autoWallpaperWifiOnly by viewModel.autoWallpaperWifiOnly.collectAsStateWithLifecycle()
    val translationSettings by viewModel.translationSettings.collectAsStateWithLifecycle()

    val notificationHostState = rememberNotificationHostState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val activity = context as? Activity
    val exportDirPermFailed = stringResource(R.string.me_export_dir_permission_failed)
    val appLockUnavailableMsg = stringResource(R.string.me_app_lock_unavailable)
    // 落盘期间忽略重复点击，否则连点会让 DataStore 并发写竞态
    var switchingLanguage by remember { mutableStateOf(false) }
    var activeDialog by remember { mutableStateOf<SettingsDialog?>(null) }
    var showChangelog by rememberSaveable { mutableStateOf(false) }
    var pendingImportBackupUri by remember { mutableStateOf<Uri?>(null) }
    var selectedCategory by rememberSaveable(category) { mutableStateOf(category) }
    val activeCategory = if (allowCategorySwitch) selectedCategory else category

    val networkDraft by viewModel.networkDraft.collectAsStateWithLifecycle()
    val translationDraft by viewModel.translationDraft.collectAsStateWithLifecycle()
    val translationValues = remember(translationSettings) { translationSettings.copy(llmPresets = emptyList()) }
    var pendingExit by remember { mutableStateOf<(() -> Unit)?>(null) }
    val hasUnsavedDraft = networkDraft != null || translationDraft != null
    fun requestExit(exit: () -> Unit) {
        if (hasUnsavedDraft) pendingExit = exit else exit()
    }
    BackHandler(enabled = hasUnsavedDraft) { requestExit(onBack) }

    if (activeCategory == MeSettingsCategory.STORAGE) {
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshStorage() }
    }

    UiMessageEffect(viewModel.message, notificationHostState)

    Scaffold(
        topBar = {
            BackTopAppBar(
                title = stringResource(activeCategory.titleRes),
                onBack = { requestExit(onBack) },
            )
        },
        snackbarHost = {
            NotificationHost(
                notificationHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.statusBars,
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        SettingsPanes(
            activeCategory = activeCategory,
            allowCategorySwitch = allowCategorySwitch,
            onSelect = { selectedCategory = it },
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding),
        ) { paneCategory, contentPadding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
            ) {
                item(key = paneCategory.routeValue) {
                    when (paneCategory) {
                        MeSettingsCategory.TRANSLATION -> MeTranslationSection(
                            settings = translationSettings,
                            draft = translationDraft ?: translationValues,
                            onDraftChange = viewModel::editTranslation,
                            onSave = viewModel::saveTranslationSettings,
                            onSavePreset = viewModel::saveLlmPreset,
                            onDeletePreset = viewModel::deleteLlmPreset,
                            onFetchModels = viewModel::fetchLlmModels,
                            onTest = viewModel::testTranslation,
                        )
                        MeSettingsCategory.NETWORK -> MeNetworkSection(
                            initial = viewModel.networkSettings,
                            draft = networkDraft ?: viewModel.networkSettings,
                            onDraftChange = viewModel::editNetwork,
                            save = viewModel::saveNetwork,
                        )
                        MeSettingsCategory.APPEARANCE -> MeAppearanceSection(
                            themeMode = themeMode,
                            dynamicColor = dynamicColor,
                            colorStyleEnabled = colorStyleEnabled,
                            bottomNavBarStyle = bottomNavBarStyle,
                            fontScale = fontScale,
                            fontFollowsSystem = fontFollowsSystem,
                            waterfallColumnsPortrait = waterfallColumnsPortrait,
                            waterfallColumnsLandscape = waterfallColumnsLandscape,
                            illustCompactCard = illustCompactCard,
                            appLanguage = appLanguage,
                            switchingLanguage = switchingLanguage,
                            onSetThemeMode = viewModel::setThemeMode,
                            onSetDynamicColor = viewModel::setDynamicColor,
                            onSetColorStyleEnabled = viewModel::setColorStyleEnabled,
                            onSetBottomNavBarStyle = viewModel::setBottomNavBarStyle,
                            onSetFontScale = viewModel::setAppFontScale,
                            onSetFontFollowsSystem = viewModel::setAppFontFollowsSystem,
                            onSetWaterfallColumnsPortrait = viewModel::setWaterfallColumnsPortrait,
                            onSetWaterfallColumnsLandscape = viewModel::setWaterfallColumnsLandscape,
                            onSetIllustCompactCard = viewModel::setIllustCompactCard,
                            onSetAppLanguage = { value, onDone ->
                                switchingLanguage = true
                                viewModel.setAppLanguage(value) { success ->
                                    switchingLanguage = false
                                    if (success) onDone()
                                }
                            },
                            onLanguageApplied = { activity?.recreate() },
                            onOpenAppearanceSetup = onOpenAppearanceSetup,
                        )

                        MeSettingsCategory.BROWSE -> MeBrowseSection(
                            novelDefaultTab = novelDefaultTab,
                            novelDefaultLanguage = novelDefaultLanguage,
                            viewerOrientation = viewerOrientation,
                            viewerVolumeKeyPaging = viewerVolumeKeyPaging,
                            viewerTapPaging = viewerTapPaging,
                            thumbImageQuality = thumbImageQuality,
                            detailImageQuality = detailImageQuality,
                            defaultBookmarkPrivate = defaultBookmarkPrivate,
                            doubleTapBookmark = doubleTapBookmark,
                            followSortMode = followSortMode,
                            clipboardLinkPrompt = clipboardLinkPrompt,
                            onSetNovelDefaultTab = viewModel::setNovelDefaultTab,
                            onSetNovelDefaultLanguage = viewModel::setNovelDefaultLanguage,
                            onSetViewerOrientation = viewModel::setViewerOrientation,
                            onSetViewerVolumeKeyPaging = viewModel::setViewerVolumeKeyPaging,
                            onSetViewerTapPaging = viewModel::setViewerTapPaging,
                            onSetThumbImageQuality = viewModel::setThumbImageQuality,
                            onSetDetailImageQuality = viewModel::setDetailImageQuality,
                            onSetDefaultBookmarkPrivate = viewModel::setDefaultBookmarkPrivate,
                            onSetDoubleTapBookmark = viewModel::setDoubleTapBookmark,
                            onSetFollowSortMode = viewModel::setFollowSortMode,
                            onSetClipboardLinkPrompt = viewModel::setClipboardLinkPrompt,
                        )

                        MeSettingsCategory.PRIVACY -> MePrivacySection(
                            hideR18 = hideR18,
                            hideAi = hideAi,
                            appLockEnabled = appLockEnabled,
                            privacyScreenEnabled = privacyScreenEnabled,
                            onSetHideR18 = viewModel::setHideR18,
                            onSetHideAi = viewModel::setHideAi,
                            onSetAppLockEnabled = { enabled ->
                                if (enabled && !DeviceAuthSupport.isAvailable(context)) {
                                    scope.launch {
                                        notificationHostState.show(appLockUnavailableMsg, NotificationType.Error)
                                    }
                                } else {
                                    viewModel.setAppLockEnabled(enabled)
                                }
                            },
                            onSetPrivacyScreenEnabled = viewModel::setPrivacyScreenEnabled,
                            onOpenBlocked = onOpenBlocked,
                        )

                        MeSettingsCategory.DESKTOP_WALLPAPER -> MeDesktopWallpaperSection(
                            widgetSource = widgetSource,
                            widgetShowInfo = widgetShowInfo,
                            autoWallpaperEnabled = autoWallpaperEnabled,
                            autoWallpaperSource = autoWallpaperSource,
                            autoWallpaperTarget = autoWallpaperTarget,
                            autoWallpaperInterval = autoWallpaperInterval,
                            autoWallpaperWifiOnly = autoWallpaperWifiOnly,
                            onSetWidgetSource = viewModel::setWidgetSource,
                            onSetWidgetShowInfo = viewModel::setWidgetShowInfo,
                            onSetAutoWallpaperEnabled = viewModel::setAutoWallpaperEnabled,
                            onSetAutoWallpaperSource = viewModel::setAutoWallpaperSource,
                            onSetAutoWallpaperTarget = viewModel::setAutoWallpaperTarget,
                            onSetAutoWallpaperInterval = viewModel::setAutoWallpaperInterval,
                            onSetAutoWallpaperWifiOnly = viewModel::setAutoWallpaperWifiOnly,
                            onApplyWallpaperNow = {
                                onApplyWallpaperNow()
                                viewModel.notifyAutoWallpaperTriggered()
                            },
                        )

                        MeSettingsCategory.STORAGE -> MeSystemSection(
                            novelExportDir = novelExportDir,
                            storage = storage,
                            storageRefreshing = storageRefreshing,
                            cacheSize = cacheSize,
                            imageCacheLimit = imageCacheLimit,
                            illustFolderByAuthor = illustFolderByAuthor,
                            illustFileNameTemplate = illustFileNameTemplate,
                            novelFileNameTemplate = novelFileNameTemplate,
                            onPickExportDir = { uri ->
                                // 只有持久化权限授予成功才覆盖下载位置，失败保留原配置
                                val granted = runCatching {
                                    context.contentResolver.takePersistableUriPermission(
                                        uri,
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                                    )
                                }.isSuccess
                                if (granted) {
                                    viewModel.setNovelExportDir(uri.toString())
                                } else {
                                    scope.launch {
                                        notificationHostState.show(exportDirPermFailed, NotificationType.Error)
                                    }
                                }
                            },
                            onResetExportDir = viewModel::resetNovelExportDir,
                            onSetIllustFolderByAuthor = viewModel::setIllustFolderByAuthor,
                            onOpenIllustFileNameTemplate = { activeDialog = SettingsDialog.ILLUST_FILE_NAME_TEMPLATE },
                            onOpenFileNameTemplate = { activeDialog = SettingsDialog.FILE_NAME_TEMPLATE },
                            onRefreshStorage = viewModel::refreshStorage,
                            onCleanUnused = viewModel::clearUnused,
                            onSetImageCacheLimit = viewModel::setImageCacheLimit,
                            onClearCache = viewModel::clearCache,
                            backupBusy = backupBusy,
                            onExportBackup = viewModel::exportBackup,
                            onRequestImportBackup = { uri ->
                                pendingImportBackupUri = uri
                                activeDialog = SettingsDialog.IMPORT_BACKUP
                            },
                        )

                        MeSettingsCategory.ABOUT -> MeAboutSection(
                            versionName = viewModel.versionName,
                            autoUpdate = autoUpdate,
                            updateChannel = updateChannel,
                            onSetAutoUpdate = viewModel::setAutoUpdate,
                            onSetUpdateChannel = viewModel::setUpdateChannel,
                            onReplayTour = { requestExit(onReplayTour) },
                            onOpenChangelog = { showChangelog = true },
                            onCheckUpdate = { viewModel.checkUpdate() },
                            onOpenDisclaimer = onOpenDisclaimer,
                        )
                    }
                }
            }
        }
    }

    when (activeDialog) {
        SettingsDialog.ILLUST_FILE_NAME_TEMPLATE -> IllustFileNameTemplateDialog(
            initialTemplate = illustFileNameTemplate,
            folderByAuthor = illustFolderByAuthor,
            onSave = { template ->
                viewModel.setIllustFileNameTemplate(template)
                activeDialog = null
            },
            onReset = {
                viewModel.resetIllustFileNameTemplate()
                activeDialog = null
            },
            onDismiss = { activeDialog = null },
        )

        SettingsDialog.FILE_NAME_TEMPLATE -> NovelFileNameTemplateDialog(
            initialSingle = novelFileNameTemplate,
            initialSeries = novelFileNameTemplateSeries,
            onSave = { single, series ->
                viewModel.setNovelFileNameTemplates(single, series)
                activeDialog = null
            },
            onReset = {
                viewModel.resetNovelFileNameTemplates()
                activeDialog = null
            },
            onDismiss = { activeDialog = null },
        )

        SettingsDialog.IMPORT_BACKUP -> ConfirmDialog(
            title = stringResource(R.string.me_backup_import_confirm_title),
            message = stringResource(R.string.me_backup_import_confirm_message),
            confirmText = stringResource(R.string.me_backup_import_confirm_action),
            variant = ConfirmDialogVariant.WARNING,
            onConfirm = {
                pendingImportBackupUri?.let(viewModel::importBackup)
                pendingImportBackupUri = null
                activeDialog = null
            },
            onDismiss = {
                pendingImportBackupUri = null
                activeDialog = null
            },
        )

        null -> Unit
    }

    pendingExit?.let { exit ->
        ConfirmDialog(
            title = stringResource(R.string.me_unsaved_discard_title),
            message = stringResource(R.string.me_unsaved_discard_message),
            confirmText = stringResource(R.string.me_unsaved_discard_action),
            variant = ConfirmDialogVariant.DANGER,
            onConfirm = {
                pendingExit = null
                exit()
            },
            onDismiss = { pendingExit = null },
        )
    }

    if (showChangelog) {
        val changelog by viewModel.changelog.collectAsStateWithLifecycle()
        MeChangelogDialog(changelog, onDismiss = { showChangelog = false })
    }

    updateRelease?.let { release ->
        UpdateReleaseDialog(
            release = release,
            currentVersion = viewModel.versionName,
            fetchHistory = viewModel::fetchHistory,
            title = stringResource(R.string.me_update_available_title, release.tagName),
            dismissText = stringResource(R.string.me_update_later),
            downloadState = updateDownloadState,
            onStartDownload = {
                if (!viewModel.startUpdateDownload(release)) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)))
                    }
                    viewModel.dismissUpdateDialog()
                }
            },
            onCancelDownload = viewModel::cancelUpdateDownload,
            onOpenBrowser = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)))
                }
            },
            onDismiss = viewModel::dismissUpdateDialog,
        )
    }
}

internal fun settingsCategoryPaneWidth(availableWidth: Dp, allowCategorySwitch: Boolean): Dp {
    if (!allowCategorySwitch || classifyWindowWidth(availableWidth.value.toInt()) != WindowSizeClass.Expanded) {
        return 0.dp
    }
    return (availableWidth * 0.32f).coerceIn(272.dp, 320.dp)
}

@Composable
private fun SettingsPanes(
    activeCategory: MeSettingsCategory,
    allowCategorySwitch: Boolean,
    onSelect: (MeSettingsCategory) -> Unit,
    modifier: Modifier = Modifier,
    detail: @Composable (MeSettingsCategory, PaddingValues) -> Unit,
) {
    val detailStates = rememberSaveableStateHolder()
    val contentPadding = PaddingValues(
        start = Spacing.lg,
        top = Spacing.md,
        end = Spacing.lg,
        bottom = Spacing.xl + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    )
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter,
    ) {
        val categoryWidth = settingsCategoryPaneWidth(maxWidth, allowCategorySwitch)
        Row(Modifier.widthIn(max = MAX_CONTENT_WIDTH_DP.dp + categoryWidth).fillMaxSize()) {
            if (categoryWidth > 0.dp) {
                LazyColumn(
                    state = rememberLazyListState(initialFirstVisibleItemIndex = activeCategory.ordinal),
                    modifier = Modifier.width(categoryWidth).fillMaxHeight().selectableGroup(),
                    contentPadding = contentPadding,
                ) {
                    item { SectionTitle(stringResource(R.string.me_section_settings)) }
                    items(MeSettingsCategory.entries, key = { it.routeValue }) { entry ->
                        val isActive = entry == activeCategory
                        val rowBg by animateColorAsState(
                            targetValue = if (isActive) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                            label = "settingsCategoryBg",
                        )
                        MeRow(
                            icon = entry.icon,
                            title = stringResource(entry.titleRes),
                            accent = entry.accent,
                            modifier = Modifier
                                .clip(AppShapes.large)
                                .background(rowBg)
                                .semantics {
                                    selected = isActive
                                    role = Role.Tab
                                },
                            onClick = { onSelect(entry) },
                        )
                    }
                }
                VerticalDivider()
            }
            val motionScheme = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = activeCategory,
                transitionSpec = {
                    fadeIn(motionScheme.fastEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec())
                },
                label = "settingsDetailSwitch",
                modifier = Modifier.weight(1f),
            ) { category ->
                detailStates.SaveableStateProvider(category.routeValue) {
                    detail(category, contentPadding)
                }
            }
        }
    }
}

private enum class SettingsDialog {
    ILLUST_FILE_NAME_TEMPLATE,
    FILE_NAME_TEMPLATE,
    IMPORT_BACKUP,
}
