package com.pixiv.reader.core.datastore

import com.pixiv.reader.core.common.config.disclaimerConfirmed
import com.pixiv.reader.feature.discover.state.ALL_SEARCH_TARGETS
import com.pixiv.reader.feature.discover.state.AiFilter
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.core.common.config.LocalFilters
import com.pixiv.reader.core.common.model.mergeBackup
import com.pixiv.reader.core.common.model.mergeSavedSearches
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.pixiv.reader.core.common.config.AppLanguage
import com.pixiv.reader.core.common.model.WallpaperPlan
import com.pixiv.reader.core.common.config.ReaderEdit
import com.pixiv.reader.core.common.config.ReaderPrefsState
import com.pixiv.reader.core.common.config.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

private val KEY_SAVED_SEARCHES = stringPreferencesKey("saved_searches")
private val KEY_DOUBLE_TAP_BOOKMARK = booleanPreferencesKey("double_tap_bookmark")
private val KEY_WATERFALL_COLUMNS_PORTRAIT = intPreferencesKey("waterfall_columns_portrait")
private val KEY_WATERFALL_COLUMNS_LANDSCAPE = intPreferencesKey("waterfall_columns_landscape")
private val KEY_THUMB_IMAGE_QUALITY = intPreferencesKey("thumb_image_quality")
private val KEY_DETAIL_IMAGE_QUALITY = intPreferencesKey("detail_image_quality")

internal fun DataStore<Preferences>.accountFlags(uid: Long) = AccountFlags(
    uid,
    read = { name ->
        val key = booleanPreferencesKey(name)
        data.map { it[key] }
    },
    write = { name, value -> edit { it[booleanPreferencesKey(name)] = value } },
)

// 同一次导入中的列数、画质和卡片样式必须来自一份 DataStore 快照。
internal fun Preferences.imageFields() = appearance().copy(
    waterfallColumnsPortrait = this[KEY_WATERFALL_COLUMNS_PORTRAIT],
    waterfallColumnsLandscape = this[KEY_WATERFALL_COLUMNS_LANDSCAPE],
    thumbImageQuality = this[KEY_THUMB_IMAGE_QUALITY],
    detailImageQuality = this[KEY_DETAIL_IMAGE_QUALITY],
    doubleTapBookmark = this[KEY_DOUBLE_TAP_BOOKMARK],
)

@Singleton
class UserPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val data get() = context.dataStore.data
    fun accountFlags(uid: Long) = context.dataStore.accountFlags(uid)

    // 系统选择的文档不属于 Pixiv 作品。只记正文摘要和字符锚点，不保存 URI，也不随设置备份。
    suspend fun documentOffset(fingerprint: String): Int =
        data.first()[intPreferencesKey("document_offset_$fingerprint")] ?: 0

    suspend fun setDocumentOffset(fingerprint: String, offset: Int) {
        setPref(intPreferencesKey("document_offset_$fingerprint"), offset)
    }

    private fun <T> pref(key: Preferences.Key<T>, default: T): Flow<T> = data.map { it[key] ?: default }.distinctUntilChanged()
    private suspend fun <T> setPref(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }
    private val startupLock = Mutex()

    // 多个控件可能连续提交。按 DataStore 的提交顺序更新首帧镜像，写失败时不覆盖旧值。
    private suspend fun editStartup(change: (MutablePreferences) -> Unit) {
        startupLock.withLock {
            val after = context.dataStore.edit { change(it) }
            openStartupMmkv(context)?.let { writeStartupSnapshotToMmkv(it, after.startup()) }
        }
    }

    suspend fun editFilters(change: (LocalFilters) -> LocalFilters) {
        context.dataStore.edit { it.applyLocalFilters(change) }
    }

    private fun Preferences.localFilters() = LocalFilters(
        works = this[KEY_BLOCKED_TARGETS].orEmpty(),
        users = blockedNames(this[KEY_BLOCKED_USERS].orEmpty()),
        tags = this[KEY_MUTED_TAGS].orEmpty().lines().filter(String::isNotBlank),
        commentRules = this[KEY_COMMENT_FILTER_RULES].orEmpty().lines().filter(String::isNotBlank),
    )

    private fun MutablePreferences.applyLocalFilters(change: (LocalFilters) -> LocalFilters) {
        val entries = this[KEY_BLOCKED_USERS].orEmpty()
        val before = localFilters()
        val after = change(before)
        if (after.works != before.works) this[KEY_BLOCKED_TARGETS] = after.works
        if (after.users != before.users) {
            // 未动到的旧条目继续保留无名称的 UID 形式和原有分隔符。
            val changed = (before.users.keys + after.users.keys).filter { before.users[it] != after.users[it] }.toSet()
            val kept = entries.filterNotTo(linkedSetOf()) { it.substringBefore('|').toLongOrNull() in changed }
            for (id in changed) after.users[id]?.let { kept += "$id|$it" }
            this[KEY_BLOCKED_USERS] = kept
        }
        if (after.tags != before.tags) {
            if (after.tags.isEmpty()) remove(KEY_MUTED_TAGS)
            else this[KEY_MUTED_TAGS] = after.tags.joinToString("\n")
        }
        if (after.commentRules != before.commentRules) {
            this[KEY_COMMENT_FILTER_RULES] = after.commentRules.joinToString("\n")
        }
    }

    private fun Preferences.readerFields(base: PreferencesBackupSnapshot = PreferencesBackupSnapshot()) = base.copy(
        readerFontSize = this[KEY_FONT_SIZE],
        readerLineSpacing = this[KEY_LINE_HEIGHT],
        readerFontFamily = this[KEY_FONT_FAMILY],
        readerTheme = this[KEY_READER_THEME],
        readerPageMode = this[KEY_PAGE_MODE],
        readerDualPageMode = this[KEY_DUAL_PAGE],
        readerFontWeight = this[KEY_FONT_WEIGHT],
        readerChineseConvert = this[KEY_CHINESE_CONVERT],
        readerParagraphIndent = this[KEY_PARAGRAPH_INDENT],
        readerParagraphSpacing = this[KEY_PARAGRAPH_SPACING],
        readerLetterSpacing = this[KEY_LETTER_SPACING],
        appLanguage = this[KEY_APP_LANGUAGE],
        viewerVolumeKeyPaging = this[KEY_VIEWER_VOLUME_KEY_PAGING],
    )

    private fun Preferences.readReaderSettings(): ReaderPrefsState = readerFields().readerSettings(
        brightness = this[KEY_BRIGHTNESS] ?: 1f,
        followSystem = this[KEY_FOLLOW_SYSTEM] ?: false,
        fontPath = this[KEY_CUSTOM_FONT_PATH].orEmpty(),
        legacyLineHeight = true,
    )

    val readerSettings = data.map { it.readReaderSettings() }.distinctUntilChanged()
    val readerFontSize = readerSettings.map { it.fontSize }.distinctUntilChanged()

    private fun Preferences.settings() = imageFields().copy(
        hideR18 = this[KEY_HIDE_R18],
        hideAi = this[KEY_HIDE_AI],
        filterSpamComments = this[KEY_FILTER_SPAM_COMMENTS],
        defaultBookmarkPrivate = this[KEY_DEFAULT_BOOKMARK_PRIVATE],
        viewerOrientation = this[KEY_VIEWER_ORIENTATION],
        viewerVolumeKeyPaging = this[KEY_VIEWER_VOLUME_KEY_PAGING],
        viewerTapPaging = this[KEY_VIEWER_TAP_PAGING],
        followSortMode = this[KEY_FOLLOW_SORT_MODE],
        clipboardLinkPrompt = this[KEY_CLIPBOARD_LINK_PROMPT],
        novelDefaultTab = this[KEY_NOVEL_DEFAULT_TAB],
        novelDefaultLanguage = this[KEY_NOVEL_DEFAULT_LANGUAGE],
        autoUpdate = this[KEY_AUTO_UPDATE],
        updateChannel = this[KEY_UPDATE_CHANNEL],
        illustFolderByAuthor = this[KEY_ILLUST_FOLDER_BY_AUTHOR],
        illustFileNameTemplate = this[KEY_ILLUST_FILE_NAME_TEMPLATE],
        novelFileNameTemplate = this[KEY_NOVEL_FILE_NAME_TEMPLATE],
        novelFileNameTemplateSeries = this[KEY_NOVEL_FILE_NAME_TEMPLATE_SERIES],
        widgetSource = this[KEY_WIDGET_SOURCE],
        widgetShowInfo = this[KEY_WIDGET_SHOW_INFO],
        autoWallpaperEnabled = this[KEY_AUTO_WALLPAPER_ENABLED],
        autoWallpaperSource = this[KEY_AUTO_WALLPAPER_SOURCE],
        autoWallpaperTarget = this[KEY_AUTO_WALLPAPER_TARGET],
        autoWallpaperInterval = this[KEY_AUTO_WALLPAPER_INTERVAL],
        autoWallpaperWifiOnly = this[KEY_AUTO_WALLPAPER_WIFI_ONLY],
    )

    val deviceSettings = data.map { prefs ->
        DeviceSettings(
            values = SettingsSnapshot(prefs.settings()),
            appLockEnabled = prefs[KEY_APP_LOCK_ENABLED] ?: false,
            privacyScreenEnabled = prefs[KEY_PRIVACY_SCREEN_ENABLED] ?: false,
            novelExportDir = prefs[KEY_NOVEL_EXPORT_DIR].orEmpty(),
            local = if (disclaimerConfirmed(prefs[KEY_DISCLAIMER_ACCEPTED_VERSION] ?: 0)) prefs.localFilters() else LocalFilters(),
        )
    }.distinctUntilChanged()

    val settings = data.map { SettingsSnapshot(it.settings()) }.distinctUntilChanged()
    private fun currentContent(prefs: Preferences) = SettingsSnapshot(prefs.settings()) to prefs.localFilters()
    suspend fun currentContent() = currentContent(data.first())

    val commentFilters = data.map { prefs ->
        prefs.localFilters().commentFilters(prefs[KEY_FILTER_SPAM_COMMENTS] ?: false)
    }.distinctUntilChanged()

    val savedSearches: Flow<String?> = data.map { it[KEY_SAVED_SEARCHES] }

    suspend fun updateSavedSearches(update: (String?) -> String?) {
        context.dataStore.edit { prefs ->
            update(prefs[KEY_SAVED_SEARCHES])?.let { prefs[KEY_SAVED_SEARCHES] = it }
        }
    }

    val disclaimerAcceptedVersion: Flow<Int> = pref(KEY_DISCLAIMER_ACCEPTED_VERSION, 0)
    val appearanceSetupComplete: Flow<Boolean?> = data.map { it[KEY_APPEARANCE_SETUP_COMPLETE] }.distinctUntilChanged()
    fun tours(uid: Long): Flow<Set<String>> = flow {
        if (uid > 0 && data.first()[legacyTourOwner] == null) {
            context.dataStore.edit { it.bindTours(uid) }
        }
        emitAll(data.map { it.seenTours(uid) }.distinctUntilChanged())
    }

    suspend fun cachedHotTags(): List<String> {
        val prefs = data.first()
        val written = prefs[KEY_HOT_TAGS_AT] ?: return emptyList()
        if (System.currentTimeMillis() - written >= HOT_TAGS_TTL_MS) return emptyList()
        return prefs[KEY_HOT_TAGS].orEmpty().lines().filter(String::isNotBlank)
    }

    suspend fun setHotTags(value: List<String>) {
        if (value.isEmpty()) return
        context.dataStore.edit {
            it[KEY_HOT_TAGS] = value.joinToString("\n")
            it[KEY_HOT_TAGS_AT] = System.currentTimeMillis()
        }
    }

    /** 纯本地就地屏蔽集合，条目格式 `illust:123` / `novel:456`，不上报服务端。 */
    val blockedTargets: Flow<Set<String>> = pref(KEY_BLOCKED_TARGETS, emptySet())

    /** 纯本地屏蔽画师集合，持久化格式 `userId|userName`，不上报服务端、不受官方拉黑名额限制。 */
    val blockedUsers: Flow<Map<Long, String>> = pref(KEY_BLOCKED_USERS, emptySet()).map { blockedNames(it) }

    private fun blockedNames(entries: Set<String>) = buildMap {
        for (raw in entries) {
            val id = raw.substringBefore('|').toLongOrNull() ?: continue
            put(id, raw.substringAfter('|', ""))
        }
    }

    val blockedUserIds: Flow<Set<Long>> = blockedUsers.map { it.keys }

    suspend fun searchFilters(): SearchFilters {
        val prefs = data.first()
        val defaults = SearchFilters()
        return SearchFilters(
            sort = prefs[KEY_SEARCH_SORT] ?: defaults.sort,
            searchTarget = prefs[KEY_SEARCH_TARGET]?.takeIf { it in ALL_SEARCH_TARGETS } ?: defaults.searchTarget,
            bookmarkNumMin = prefs[KEY_SEARCH_BOOKMARK_MIN]?.takeIf { it > 0 },
            keywordUsersBucket = prefs[KEY_SEARCH_KEYWORD_USERS]?.takeIf { it > 0 },
            aiType = AiFilter.fromWire(prefs[KEY_SEARCH_AI_TYPE] ?: 0),
        )
    }

    suspend fun saveSearchFilters(value: SearchFilters) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SEARCH_SORT] = value.sort
            prefs[KEY_SEARCH_TARGET] = value.searchTarget
            prefs[KEY_SEARCH_BOOKMARK_MIN] = value.bookmarkNumMin ?: 0
            prefs[KEY_SEARCH_KEYWORD_USERS] = value.keywordUsersBucket ?: 0
            prefs[KEY_SEARCH_AI_TYPE] = value.aiType.wire
        }
    }

    /** SAF tree URI；空串表示回退应用私有目录 `filesDir/Downloads/novels`。 */
    val novelExportDir: Flow<String> = pref(KEY_NOVEL_EXPORT_DIR, "")
    val hideAi: Flow<Boolean> = pref(KEY_HIDE_AI, false)
    // 一次备份导入可同时改变多项过滤偏好，不能用不同批次的值拼出临时快照键。
    val feedFilter = data.map { prefs ->
        val (settings, local) = currentContent(prefs)
        settings.feedFilter(local)
    }.distinctUntilChanged()

    suspend fun wallpaperPlan(uid: Long, generation: Long): WallpaperPlan? {
        val (settings, local) = currentContent()
        return settings.wallpaperPlan(uid, generation, local)
    }

    val saucenaoApiKey: Flow<String> = pref(KEY_SAUCENAO_API_KEY, "")
    val notificationPermissionPrompted: Flow<Boolean> = pref(KEY_NOTIFICATION_PERMISSION_PROMPTED, false)

    suspend fun setReaderFontSize(value: Float) = setPref(KEY_FONT_SIZE, value)
    suspend fun setReaderCustomFontPath(value: String) = setPref(KEY_CUSTOM_FONT_PATH, value)

    suspend fun editReader(change: ReaderEdit) {
        context.dataStore.edit { prefs ->
            val old = prefs.readReaderSettings()
            val update = ReaderUpdate(old, change)
            if (update.reset) {
                prefs.remove(KEY_FONT_SIZE)
                prefs.remove(KEY_LINE_HEIGHT)
                prefs.remove(KEY_FONT_FAMILY)
                prefs.remove(KEY_FONT_WEIGHT)
                prefs.remove(KEY_PARAGRAPH_INDENT)
                prefs.remove(KEY_PARAGRAPH_SPACING)
                prefs.remove(KEY_LETTER_SPACING)
                prefs.remove(KEY_DUAL_PAGE)
                return@edit
            }
            val next = update.next
            prefs.applyReaderPatch(update.changes)
            if (old.brightness != next.brightness) prefs[KEY_BRIGHTNESS] = next.brightness
            if (old.followSystem != next.followSystem) prefs[KEY_FOLLOW_SYSTEM] = next.followSystem
            update.changes.viewerVolumeKeyPaging?.let { prefs[KEY_VIEWER_VOLUME_KEY_PAGING] = it }
        }
    }

    private fun MutablePreferences.applyReaderPatch(patch: PreferencesBackupSnapshot) {
        patch.readerFontSize?.let { this[KEY_FONT_SIZE] = it }
        patch.readerLineSpacing?.let { this[KEY_LINE_HEIGHT] = it }
        patch.readerFontFamily?.let { this[KEY_FONT_FAMILY] = it }
        patch.readerTheme?.let { this[KEY_READER_THEME] = it }
        patch.readerPageMode?.let { this[KEY_PAGE_MODE] = it }
        patch.readerDualPageMode?.let { this[KEY_DUAL_PAGE] = it }
        patch.readerFontWeight?.let { this[KEY_FONT_WEIGHT] = it }
        patch.readerChineseConvert?.let { this[KEY_CHINESE_CONVERT] = it }
        patch.readerParagraphIndent?.let { this[KEY_PARAGRAPH_INDENT] = it }
        patch.readerParagraphSpacing?.let { this[KEY_PARAGRAPH_SPACING] = it }
        patch.readerLetterSpacing?.let { this[KEY_LETTER_SPACING] = it }
    }

    suspend fun setDisclaimerAcceptedVersion(value: Int) = editStartup { it[KEY_DISCLAIMER_ACCEPTED_VERSION] = value }
    suspend fun setAppearanceSetupComplete(value: Boolean) = editStartup { it[KEY_APPEARANCE_SETUP_COMPLETE] = value }

    // 首次向导只填写语言和主题，跳过时也不触碰任何已有设置。
    suspend fun finishAppearance(language: String?, theme: ThemeMode?) = editStartup { prefs ->
        if (language != null) prefs[KEY_APP_LANGUAGE] = AppLanguage.from(language)
        if (theme != null) prefs[KEY_THEME_MODE] = theme.value
        prefs[KEY_APPEARANCE_SETUP_COMPLETE] = true
    }

    suspend fun updateTours(uid: Long, change: (Set<String>) -> Set<String>) {
        if (uid <= 0L) return
        editStartup { it.editTours(uid, change) }
    }

    suspend fun setAppLockEnabled(value: Boolean) = editStartup { it[KEY_APP_LOCK_ENABLED] = value }
    suspend fun setPrivacyScreenEnabled(value: Boolean) = editStartup { it[KEY_PRIVACY_SCREEN_ENABLED] = value }
    suspend fun setNovelExportDir(value: String) = setPref(KEY_NOVEL_EXPORT_DIR, value)
    suspend fun setHideAi(value: Boolean) = setPref(KEY_HIDE_AI, value)
    suspend fun setSaucenaoApiKey(value: String) = setPref(KEY_SAUCENAO_API_KEY, value)

    /** 导出可跨设备迁移的偏好快照（排除登录凭证、设备本地路径与生物识别锁）。 */
    suspend fun exportBackupSnapshot(): PreferencesBackupSnapshot {
        val prefs = context.dataStore.data.first()
        return prefs.readerFields(prefs.settings()).copy(
            filterSpamComments = prefs[KEY_FILTER_SPAM_COMMENTS],
            commentFilterRules = prefs[KEY_COMMENT_FILTER_RULES]?.split("\n")?.filter(String::isNotBlank).orEmpty(),
            mutedTags = prefs[KEY_MUTED_TAGS]?.split("\n")?.filter(String::isNotBlank).orEmpty(),
            blockedTargets = prefs[KEY_BLOCKED_TARGETS]?.toList().orEmpty(),
            blockedUsers = prefs[KEY_BLOCKED_USERS]?.toList().orEmpty(),
            savedSearchesJson = prefs[KEY_SAVED_SEARCHES],
        )
    }

    suspend fun saveSettings(change: PreferencesBackupSnapshot) = applySettings(change, restoring = false)

    suspend fun importBackupSnapshot(snapshot: PreferencesBackupSnapshot) = applySettings(snapshot, restoring = true)

    private suspend fun applySettings(change: PreferencesBackupSnapshot, restoring: Boolean) {
        val patch = change.validated()
        val apply: (MutablePreferences) -> Unit = { prefs ->
            patch.themeMode?.let { prefs[KEY_THEME_MODE] = it }
            patch.dynamicColor?.let { prefs[KEY_DYNAMIC_COLOR] = it }
            patch.colorStyleEnabled?.let { prefs[KEY_COLOR_STYLE] = it }
            patch.bottomNavBarStyle?.let { prefs[KEY_BOTTOM_NAV_BAR_STYLE] = it }
            patch.appFontScale?.let { prefs[KEY_APP_FONT_SCALE] = it }
            patch.appFontFollowsSystem?.let { prefs[KEY_APP_FONT_FOLLOW_SYSTEM] = it }
            patch.appLanguage?.let { prefs[KEY_APP_LANGUAGE] = it }
            patch.waterfallColumnsPortrait?.let { prefs[KEY_WATERFALL_COLUMNS_PORTRAIT] = it }
            patch.waterfallColumnsLandscape?.let { prefs[KEY_WATERFALL_COLUMNS_LANDSCAPE] = it }
            patch.illustCompactCard?.let { prefs[KEY_ILLUST_COMPACT_CARD] = it }
            patch.thumbImageQuality?.let { prefs[KEY_THUMB_IMAGE_QUALITY] = it }
            patch.detailImageQuality?.let { prefs[KEY_DETAIL_IMAGE_QUALITY] = it }
            patch.imageCacheLimit?.let { prefs[KEY_IMAGE_CACHE_LIMIT] = it }
            patch.hideR18?.let { prefs[KEY_HIDE_R18] = it }
            patch.hideAi?.let { prefs[KEY_HIDE_AI] = it }
            patch.defaultBookmarkPrivate?.let { prefs[KEY_DEFAULT_BOOKMARK_PRIVATE] = it }
            patch.doubleTapBookmark?.let { prefs[KEY_DOUBLE_TAP_BOOKMARK] = it }
            patch.viewerOrientation?.let { prefs[KEY_VIEWER_ORIENTATION] = it }
            patch.viewerVolumeKeyPaging?.let { prefs[KEY_VIEWER_VOLUME_KEY_PAGING] = it }
            patch.viewerTapPaging?.let { prefs[KEY_VIEWER_TAP_PAGING] = it }
            patch.followSortMode?.let { prefs[KEY_FOLLOW_SORT_MODE] = it }
            patch.clipboardLinkPrompt?.let { prefs[KEY_CLIPBOARD_LINK_PROMPT] = it }
            patch.novelDefaultTab?.let { prefs[KEY_NOVEL_DEFAULT_TAB] = it }
            patch.novelDefaultLanguage?.let { prefs[KEY_NOVEL_DEFAULT_LANGUAGE] = it }
            patch.autoUpdate?.let { prefs[KEY_AUTO_UPDATE] = it }
            patch.updateChannel?.let { prefs[KEY_UPDATE_CHANNEL] = it }
            patch.illustFolderByAuthor?.let { prefs[KEY_ILLUST_FOLDER_BY_AUTHOR] = it }
            patch.illustFileNameTemplate?.let { prefs[KEY_ILLUST_FILE_NAME_TEMPLATE] = it }
            patch.novelFileNameTemplate?.let { prefs[KEY_NOVEL_FILE_NAME_TEMPLATE] = it }
            patch.novelFileNameTemplateSeries?.let { prefs[KEY_NOVEL_FILE_NAME_TEMPLATE_SERIES] = it }
            patch.filterSpamComments?.let { prefs[KEY_FILTER_SPAM_COMMENTS] = it }
            patch.widgetSource?.let { prefs[KEY_WIDGET_SOURCE] = it }
            patch.widgetShowInfo?.let { prefs[KEY_WIDGET_SHOW_INFO] = it }
            patch.autoWallpaperEnabled?.let { prefs[KEY_AUTO_WALLPAPER_ENABLED] = it }
            patch.autoWallpaperSource?.let { prefs[KEY_AUTO_WALLPAPER_SOURCE] = it }
            patch.autoWallpaperTarget?.let { prefs[KEY_AUTO_WALLPAPER_TARGET] = it }
            patch.autoWallpaperInterval?.let { prefs[KEY_AUTO_WALLPAPER_INTERVAL] = it }
            patch.autoWallpaperWifiOnly?.let { prefs[KEY_AUTO_WALLPAPER_WIFI_ONLY] = it }
            prefs.applyReaderPatch(patch)
            if (restoring) {
                prefs.applyLocalFilters { it.mergeBackup(patch) }
                patch.savedSearchesJson?.let { incoming ->
                    mergeSavedSearches(prefs[KEY_SAVED_SEARCHES], incoming)?.let { prefs[KEY_SAVED_SEARCHES] = it }
                }
                // 旧版可能携带搜图密钥。仅恢复，绝不从当前设置投影到备份。
                patch.saucenaoApiKey?.takeIf(String::isNotBlank)?.let { prefs[KEY_SAUCENAO_API_KEY] = it }
            }
        }
        if (patch.themeMode != null || patch.dynamicColor != null || patch.colorStyleEnabled != null ||
            patch.bottomNavBarStyle != null || patch.appFontScale != null || patch.appFontFollowsSystem != null ||
            patch.appLanguage != null || patch.illustCompactCard != null || patch.imageCacheLimit != null
        ) editStartup(apply) else context.dataStore.edit { apply(it) }
    }

    suspend fun setNotificationPermissionPrompted(value: Boolean) = setPref(KEY_NOTIFICATION_PERMISSION_PROMPTED, value)

    private companion object {
        val KEY_FONT_SIZE = floatPreferencesKey("reader_font_size")
        val KEY_LINE_HEIGHT = floatPreferencesKey("reader_line_height")
        val KEY_FONT_FAMILY = stringPreferencesKey("reader_font_family")
        val KEY_READER_THEME = intPreferencesKey("reader_theme")
        val KEY_PAGE_MODE = intPreferencesKey("reader_page_mode")
        val KEY_DUAL_PAGE = intPreferencesKey("reader_dual_page_mode")
        val KEY_BRIGHTNESS = floatPreferencesKey("reader_brightness")
        val KEY_FOLLOW_SYSTEM = booleanPreferencesKey("reader_follow_system")
        val KEY_CUSTOM_FONT_PATH = stringPreferencesKey("reader_custom_font_path")
        val KEY_FONT_WEIGHT = intPreferencesKey("reader_font_weight")
        val KEY_CHINESE_CONVERT = intPreferencesKey("reader_chinese_convert")
        val KEY_PARAGRAPH_INDENT = intPreferencesKey("reader_paragraph_indent")
        val KEY_PARAGRAPH_SPACING = floatPreferencesKey("reader_paragraph_spacing")
        val KEY_LETTER_SPACING = floatPreferencesKey("reader_letter_spacing")
        val KEY_AUTO_UPDATE = booleanPreferencesKey("auto_update")
        val KEY_UPDATE_CHANNEL = intPreferencesKey("update_channel")
        val KEY_NOVEL_DEFAULT_TAB = intPreferencesKey("novel_default_tab")
        val KEY_NOVEL_DEFAULT_LANGUAGE = intPreferencesKey("novel_default_language")
        val KEY_VIEWER_ORIENTATION = intPreferencesKey("viewer_orientation")
        val KEY_VIEWER_VOLUME_KEY_PAGING = booleanPreferencesKey("viewer_volume_key_paging")
        val KEY_VIEWER_TAP_PAGING = booleanPreferencesKey("viewer_tap_paging")
        val KEY_FOLLOW_SORT_MODE = intPreferencesKey("follow_sort_mode")
        const val HOT_TAGS_TTL_MS = 24L * 60 * 60 * 1000
        val KEY_HOT_TAGS = stringPreferencesKey("hot_tags")
        val KEY_HOT_TAGS_AT = longPreferencesKey("hot_tags_updated_at")
        val KEY_MUTED_TAGS = stringPreferencesKey("muted_tags")
        val KEY_BLOCKED_TARGETS = stringSetPreferencesKey("blocked_targets")
        val KEY_BLOCKED_USERS = stringSetPreferencesKey("blocked_users")
        val KEY_FILTER_SPAM_COMMENTS = booleanPreferencesKey("filter_spam_comments")
        val KEY_COMMENT_FILTER_RULES = stringPreferencesKey("comment_filter_rules")
        val KEY_NOVEL_EXPORT_DIR = stringPreferencesKey("novel_export_dir")
        val KEY_NOVEL_FILE_NAME_TEMPLATE = stringPreferencesKey("novel_file_name_template")
        val KEY_NOVEL_FILE_NAME_TEMPLATE_SERIES = stringPreferencesKey("novel_file_name_template_series")
        val KEY_HIDE_R18 = booleanPreferencesKey("hide_r18")
        val KEY_HIDE_AI = booleanPreferencesKey("hide_ai")
        val KEY_DEFAULT_BOOKMARK_PRIVATE = booleanPreferencesKey("default_bookmark_private")
        val KEY_SAUCENAO_API_KEY = stringPreferencesKey("saucenao_api_key")
        val KEY_ILLUST_FOLDER_BY_AUTHOR = booleanPreferencesKey("illust_folder_by_author")
        val KEY_ILLUST_FILE_NAME_TEMPLATE = stringPreferencesKey("illust_file_name_template")
        val KEY_NOTIFICATION_PERMISSION_PROMPTED = booleanPreferencesKey("notification_permission_prompted")
        val KEY_CLIPBOARD_LINK_PROMPT = booleanPreferencesKey("clipboard_link_prompt")
        val KEY_SEARCH_SORT = stringPreferencesKey("search_filter_sort")
        val KEY_SEARCH_TARGET = stringPreferencesKey("search_filter_target")
        val KEY_SEARCH_BOOKMARK_MIN = intPreferencesKey("search_filter_bookmark_min")
        val KEY_SEARCH_KEYWORD_USERS = intPreferencesKey("search_filter_keyword_users")
        val KEY_SEARCH_AI_TYPE = intPreferencesKey("search_filter_ai_type")
        val KEY_WIDGET_SOURCE = intPreferencesKey("widget_source")
        val KEY_WIDGET_SHOW_INFO = booleanPreferencesKey("widget_show_info")
        val KEY_AUTO_WALLPAPER_ENABLED = booleanPreferencesKey("auto_wallpaper_enabled")
        val KEY_AUTO_WALLPAPER_SOURCE = intPreferencesKey("auto_wallpaper_source")
        val KEY_AUTO_WALLPAPER_TARGET = intPreferencesKey("auto_wallpaper_target")
        val KEY_AUTO_WALLPAPER_INTERVAL = intPreferencesKey("auto_wallpaper_interval")
        val KEY_AUTO_WALLPAPER_WIFI_ONLY = booleanPreferencesKey("auto_wallpaper_wifi_only")
    }
}
