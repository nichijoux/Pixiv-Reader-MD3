package com.pixiv.reader.core.datastore

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.pixiv.reader.core.common.config.AppLanguage
import com.pixiv.reader.core.common.config.AutoWallpaperInterval
import com.pixiv.reader.core.common.config.AutoWallpaperSource
import com.pixiv.reader.core.common.config.AutoWallpaperTarget
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.DetailImageQuality
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.ImageCacheLimit
import com.pixiv.reader.core.common.config.NovelDefaultTab
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.config.ReaderDualPageMode
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.common.config.ThemeMode
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.common.config.UpdateChannel
import com.pixiv.reader.core.common.config.WidgetSource
import com.pixiv.reader.core.common.format.IllustFileNameTemplate
import com.pixiv.reader.core.common.format.NovelFileNameTemplate
import com.pixiv.reader.core.common.config.ViewerOrientation
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val KEY_SAVED_SEARCHES = stringPreferencesKey("saved_searches")

@Singleton
class UserPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val data get() = context.dataStore.data
    // 系统选择的文档不属于 Pixiv 作品。只记正文摘要和字符锚点，不保存 URI，也不随设置备份。
    suspend fun documentOffset(fingerprint: String): Int =
        data.first()[intPreferencesKey("document_offset_$fingerprint")] ?: 0

    suspend fun setDocumentOffset(fingerprint: String, offset: Int) {
        setPref(intPreferencesKey("document_offset_$fingerprint"), offset)
    }

    private fun <T> pref(key: Preferences.Key<T>, default: T): Flow<T> = data.map { it[key] ?: default }.distinctUntilChanged()
    private fun <E> enumPref(key: Preferences.Key<Int>, default: Int, from: (Int) -> E): Flow<E> =
        pref(key, default).map { from(it) }
    private fun lineListPref(key: Preferences.Key<String>): Flow<List<String>> =
        pref(key, "").map { it.splitToSequence('\n').filter(String::isNotBlank).toList() }
    private suspend fun <T> setPref(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }
    private suspend fun <T> setStartupPref(key: Preferences.Key<T>, value: T) {
        setPref(key, value)
        openStartupMmkv(context)?.let { kv ->
            when (value) {
                is Boolean -> kv.encode(key.name, value)
                is Int -> kv.encode(key.name, value)
                is Float -> kv.encode(key.name, value)
                is String -> kv.encode(key.name, value)
            }
        }
    }
    private suspend fun editLineList(
        key: Preferences.Key<String>,
        item: String,
        add: Boolean,
        replaceNewlines: Boolean = false,
    ) {
        val normalized = item.trim().let { if (replaceNewlines) it.replace("\n", " ") else it }
        if (normalized.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[key]?.split("\n")?.map(String::trim)?.filter(String::isNotBlank).orEmpty()
            if (add) {
                if (normalized !in current) prefs[key] = (current + normalized).joinToString("\n")
            } else {
                prefs[key] = current.filter { it != normalized }.joinToString("\n")
            }
        }
    }

    val readerFontSize: Flow<Float> = pref(KEY_FONT_SIZE, 17f)
    /** 行距增量（em，-1.0..1.0），实际行高倍数 = 1.6 + 增量。 */
    val readerLineSpacing: Flow<Float> = data.map {
        val raw = it[KEY_LINE_HEIGHT] ?: 0.45f
        // 兼容旧版直接存倍数（1.4~2.6）：>1 视为旧值转增量
        if (raw > 1f) raw - 1.6f else raw
    }
    val readerFontFamily: Flow<String> = pref(KEY_FONT_FAMILY, "serif")
    val readerTheme: Flow<ReaderThemeMode> = enumPref(KEY_READER_THEME, ReaderThemeMode.PAPER.value, ReaderThemeMode::from)
    val readerPageMode: Flow<ReaderPageMode> = enumPref(KEY_PAGE_MODE, ReaderPageMode.SCROLL.value, ReaderPageMode::from)
    val readerDualPageMode: Flow<ReaderDualPageMode> =
        enumPref(KEY_DUAL_PAGE, ReaderDualPageMode.LANDSCAPE_OR_TABLET.value, ReaderDualPageMode::from)
    val readerBrightness: Flow<Float> = pref(KEY_BRIGHTNESS, 1f)
    val readerFollowSystem: Flow<Boolean> = pref(KEY_FOLLOW_SYSTEM, false)
    val readerCustomFontPath: Flow<String> = pref(KEY_CUSTOM_FONT_PATH, "")
    val readerFontWeight: Flow<Int> = pref(KEY_FONT_WEIGHT, 400)
    /** 0 关闭 / 1 简→繁 / 2 繁→简（仅中文界面展示）。 */
    val readerChineseConvert: Flow<Int> = pref(KEY_CHINESE_CONVERT, 0)
    /** 段首全角空格缩进数（0..4）。 */
    val readerParagraphIndent: Flow<Int> = pref(KEY_PARAGRAPH_INDENT, 2)
    /** 段距（em，0..2.0），实际空白高度 = 值 × 字号。 */
    val readerParagraphSpacing: Flow<Float> = pref(KEY_PARAGRAPH_SPACING, 0.6f)
    /** 字距（em，-0.5..0.5），实际间距 = 值 × 字号。 */
    val readerLetterSpacing: Flow<Float> = pref(KEY_LETTER_SPACING, 0f)

    val dynamicColor: Flow<Boolean> = pref(KEY_DYNAMIC_COLOR, true)
    val colorStyleEnabled: Flow<Boolean> = pref(KEY_COLOR_STYLE, false)
    val bottomNavBarStyle: Flow<BottomNavBarStyle> =
        enumPref(KEY_BOTTOM_NAV_BAR_STYLE, BottomNavBarStyle.DOCKED.value, BottomNavBarStyle::from)
    val themeMode: Flow<ThemeMode> = enumPref(KEY_THEME_MODE, ThemeMode.FOLLOW_SYSTEM.value, ThemeMode::from)
    val appFontScale: Flow<Float> = pref(KEY_APP_FONT_SCALE, 1f)
    val appFontFollowsSystem: Flow<Boolean> = data.map { it.appFontFollowsSystem() }
    val appFontScaleOverride: Flow<Float?> = data.map { prefs ->
        if (prefs.appFontFollowsSystem()) null else prefs[KEY_APP_FONT_SCALE] ?: 1f
    }
    val savedSearches: Flow<String?> = data.map { it[KEY_SAVED_SEARCHES] }

    suspend fun updateSavedSearches(update: (String?) -> String) {
        context.dataStore.edit { it[KEY_SAVED_SEARCHES] = update(it[KEY_SAVED_SEARCHES]) }
    }

    val appLanguage: Flow<String> = pref(KEY_APP_LANGUAGE, AppLanguage.SYSTEM)
    val disclaimerAcceptedVersion: Flow<Int> = pref(KEY_DISCLAIMER_ACCEPTED_VERSION, 0)
    val appearanceSetupComplete: Flow<Boolean?> = data.map { it[KEY_APPEARANCE_SETUP_COMPLETE] }.distinctUntilChanged()
    val illustDetailTourComplete: Flow<Boolean> = pref(KEY_ILLUST_DETAIL_TOUR_COMPLETE, false)
    val novelDetailTourComplete: Flow<Boolean> = pref(KEY_NOVEL_DETAIL_TOUR_COMPLETE, false)
    val viewerGestureHintComplete: Flow<Boolean> = pref(KEY_VIEWER_GESTURE_HINT_COMPLETE, false)
    val readerGestureHintComplete: Flow<Boolean> = pref(KEY_READER_GESTURE_HINT_COMPLETE, false)
    val clipboardLinkPrompt: Flow<Boolean> = pref(KEY_CLIPBOARD_LINK_PROMPT, true)
    val autoUpdate: Flow<Boolean> = pref(KEY_AUTO_UPDATE, true)
    val updateChannel: Flow<UpdateChannel> =
        enumPref(KEY_UPDATE_CHANNEL, UpdateChannel.STABLE.value, UpdateChannel::from)
    val novelDefaultTab: Flow<NovelDefaultTab> =
        enumPref(KEY_NOVEL_DEFAULT_TAB, NovelDefaultTab.RECOMMEND.value, NovelDefaultTab::from)
    val novelDefaultLanguage: Flow<NovelLanguageFilter> =
        enumPref(KEY_NOVEL_DEFAULT_LANGUAGE, NovelLanguageFilter.ALL.value, NovelLanguageFilter::from)
    val viewerOrientation: Flow<ViewerOrientation> =
        enumPref(KEY_VIEWER_ORIENTATION, ViewerOrientation.HORIZONTAL.value, ViewerOrientation::from)
    val viewerVolumeKeyPaging: Flow<Boolean> = pref(KEY_VIEWER_VOLUME_KEY_PAGING, false)
    val viewerTapPaging: Flow<Boolean> = pref(KEY_VIEWER_TAP_PAGING, false)
    val followSortMode: Flow<FollowSortMode> =
        enumPref(KEY_FOLLOW_SORT_MODE, FollowSortMode.FOLLOW_TIME.value, FollowSortMode::from)
    val hotTags: Flow<List<String>> = lineListPref(KEY_HOT_TAGS)
    val hotTagsUpdatedAt: Flow<Long> = pref(KEY_HOT_TAGS_AT, 0L)
    val mutedTags: Flow<List<String>> = lineListPref(KEY_MUTED_TAGS)

    /** 纯本地就地屏蔽集合，条目格式 `illust:123` / `novel:456`，不上报服务端。 */
    val blockedTargets: Flow<Set<String>> = pref(KEY_BLOCKED_TARGETS, emptySet())

    /** 纯本地屏蔽画师集合，持久化格式 `userId|userName`，不上报服务端、不受官方拉黑名额限制。 */
    val blockedUsers: Flow<Map<Long, String>> = pref(KEY_BLOCKED_USERS, emptySet()).map { entries ->
        buildMap {
            for (raw in entries) {
                val sep = raw.indexOf('|')
                val id = (if (sep >= 0) raw.substring(0, sep) else raw).toLongOrNull() ?: continue
                put(id, if (sep >= 0) raw.substring(sep + 1) else "")
            }
        }
    }
    val blockedUserIds: Flow<Set<Long>> = blockedUsers.map { it.keys }

    val appLockEnabled: Flow<Boolean> = pref(KEY_APP_LOCK_ENABLED, false)
    val privacyScreenEnabled: Flow<Boolean> = pref(KEY_PRIVACY_SCREEN_ENABLED, false)
    val filterSpamComments: Flow<Boolean> = pref(KEY_FILTER_SPAM_COMMENTS, false)
    val commentFilterRules: Flow<List<String>> = lineListPref(KEY_COMMENT_FILTER_RULES)

    val searchFilterSort: Flow<String> = pref(KEY_SEARCH_SORT, "popular_desc")
    val searchFilterTarget: Flow<String> = pref(KEY_SEARCH_TARGET, "partial_match_for_tags")
    val searchFilterBookmarkMin: Flow<Int> = pref(KEY_SEARCH_BOOKMARK_MIN, 0)
    /** `Xusers入り` 关键字后缀档（0 = 不限）。 */
    val searchFilterKeywordUsers: Flow<Int> = pref(KEY_SEARCH_KEYWORD_USERS, 0)
    /** 0 全部 / 1 仅人绘 / 2 仅 AI。 */
    val searchFilterAiType: Flow<Int> = pref(KEY_SEARCH_AI_TYPE, 0)

    /** SAF tree URI；空串表示回退应用私有目录 `filesDir/Downloads/novels`。 */
    val novelExportDir: Flow<String> = pref(KEY_NOVEL_EXPORT_DIR, "")
    val novelFileNameTemplate: Flow<String> = pref(KEY_NOVEL_FILE_NAME_TEMPLATE, NovelFileNameTemplate.DEFAULT_SINGLE)
    val novelFileNameTemplateSeries: Flow<String> =
        pref(KEY_NOVEL_FILE_NAME_TEMPLATE_SERIES, NovelFileNameTemplate.DEFAULT_SERIES)

    val hideR18: Flow<Boolean> = pref(KEY_HIDE_R18, false)
    val hideAi: Flow<Boolean> = pref(KEY_HIDE_AI, false)
    // 一次备份导入可同时改变多项过滤偏好，不能用不同批次的值拼出临时快照键。
    val feedFilter: Flow<FeedFilter> = data.map { prefs ->
        FeedFilter(
            content = ContentFilterConfig(prefs[KEY_HIDE_R18] ?: false, prefs[KEY_HIDE_AI] ?: false),
            mutedTags = prefs[KEY_MUTED_TAGS].orEmpty().lineSequence().map { it.trim().lowercase() }
                .filter(String::isNotBlank).toSet(),
            blockedUsers = prefs[KEY_BLOCKED_USERS].orEmpty().mapNotNullTo(mutableSetOf()) {
                it.substringBefore('|').toLongOrNull()?.takeIf { id -> id > 0 }
            },
            language = NovelLanguageFilter.from(prefs[KEY_NOVEL_DEFAULT_LANGUAGE] ?: NovelLanguageFilter.ALL.value),
            blockedWorks = prefs[KEY_BLOCKED_TARGETS].orEmpty(),
        )
    }.distinctUntilChanged()

    val defaultBookmarkPrivate: Flow<Boolean> = pref(KEY_DEFAULT_BOOKMARK_PRIVATE, false)
    val doubleTapBookmark: Flow<Boolean> = pref(KEY_DOUBLE_TAP_BOOKMARK, true)
    val saucenaoApiKey: Flow<String> = pref(KEY_SAUCENAO_API_KEY, "")
    val widgetSource: Flow<WidgetSource> =
        enumPref(KEY_WIDGET_SOURCE, WidgetSource.DAILY_RANKING.value, WidgetSource::from)
    val widgetShowInfo: Flow<Boolean> = pref(KEY_WIDGET_SHOW_INFO, true)
    val autoWallpaperEnabled: Flow<Boolean> = pref(KEY_AUTO_WALLPAPER_ENABLED, false)
    val autoWallpaperSource: Flow<AutoWallpaperSource> =
        enumPref(KEY_AUTO_WALLPAPER_SOURCE, AutoWallpaperSource.DAILY_RANKING.value, AutoWallpaperSource::from)
    val autoWallpaperTarget: Flow<AutoWallpaperTarget> =
        enumPref(KEY_AUTO_WALLPAPER_TARGET, AutoWallpaperTarget.BOTH.value, AutoWallpaperTarget::from)
    val autoWallpaperInterval: Flow<AutoWallpaperInterval> =
        enumPref(KEY_AUTO_WALLPAPER_INTERVAL, AutoWallpaperInterval.HOURS_24.value, AutoWallpaperInterval::from)
    val autoWallpaperWifiOnly: Flow<Boolean> = pref(KEY_AUTO_WALLPAPER_WIFI_ONLY, true)
    val illustFolderByAuthor: Flow<Boolean> = pref(KEY_ILLUST_FOLDER_BY_AUTHOR, false)
    val illustFileNameTemplate: Flow<String> = pref(KEY_ILLUST_FILE_NAME_TEMPLATE, IllustFileNameTemplate.DEFAULT)
    val notificationPermissionPrompted: Flow<Boolean> = pref(KEY_NOTIFICATION_PERMISSION_PROMPTED, false)
    val waterfallColumnsPortrait: Flow<Int> = pref(KEY_WATERFALL_COLUMNS_PORTRAIT, 0)
    val waterfallColumnsLandscape: Flow<Int> = pref(KEY_WATERFALL_COLUMNS_LANDSCAPE, 0)
    val illustCompactCard: Flow<Boolean> = pref(KEY_ILLUST_COMPACT_CARD, false)
    val thumbImageQuality: Flow<ThumbImageQuality> =
        enumPref(KEY_THUMB_IMAGE_QUALITY, ThumbImageQuality.MEDIUM.value, ThumbImageQuality::from)
    val detailImageQuality: Flow<DetailImageQuality> =
        enumPref(KEY_DETAIL_IMAGE_QUALITY, DetailImageQuality.LARGE.value, DetailImageQuality::from)
    val imageCacheLimit: Flow<ImageCacheLimit> =
        enumPref(KEY_IMAGE_CACHE_LIMIT, ImageCacheLimit.MB_256.value, ImageCacheLimit::from)

    suspend fun setReaderFontSize(value: Float) = setPref(KEY_FONT_SIZE, value)
    suspend fun setReaderLineSpacing(value: Float) = setPref(KEY_LINE_HEIGHT, value)
    suspend fun setReaderFontFamily(value: String) = setPref(KEY_FONT_FAMILY, value)
    suspend fun setReaderManualTheme(value: ReaderThemeMode) {
        context.dataStore.edit {
            it[KEY_READER_THEME] = value.value
            it[KEY_FOLLOW_SYSTEM] = false
        }
    }

    suspend fun setReaderPageMode(value: ReaderPageMode) = setPref(KEY_PAGE_MODE, value.value)
    suspend fun setReaderDualPageMode(value: ReaderDualPageMode) = setPref(KEY_DUAL_PAGE, value.value)
    suspend fun setReaderBrightness(value: Float) = setPref(KEY_BRIGHTNESS, value)
    suspend fun setReaderFollowSystem(value: Boolean) = setPref(KEY_FOLLOW_SYSTEM, value)
    suspend fun setReaderCustomFontPath(value: String) = setPref(KEY_CUSTOM_FONT_PATH, value)
    suspend fun setReaderFontWeight(value: Int) = setPref(KEY_FONT_WEIGHT, value)
    suspend fun setReaderChineseConvert(value: Int) = setPref(KEY_CHINESE_CONVERT, value)
    suspend fun setReaderParagraphIndent(value: Int) = setPref(KEY_PARAGRAPH_INDENT, value)
    suspend fun setReaderParagraphSpacing(value: Float) = setPref(KEY_PARAGRAPH_SPACING, value)
    suspend fun setReaderLetterSpacing(value: Float) = setPref(KEY_LETTER_SPACING, value)
    suspend fun resetReaderTypography() {
        // 一次清除排版覆盖项，由各偏好流恢复初始值，保留导入字体文件和阅读模式。
        context.dataStore.edit { prefs ->
            prefs.remove(KEY_FONT_SIZE)
            prefs.remove(KEY_LINE_HEIGHT)
            prefs.remove(KEY_FONT_FAMILY)
            prefs.remove(KEY_FONT_WEIGHT)
            prefs.remove(KEY_PARAGRAPH_INDENT)
            prefs.remove(KEY_PARAGRAPH_SPACING)
            prefs.remove(KEY_LETTER_SPACING)
            prefs.remove(KEY_DUAL_PAGE)
        }
    }

    suspend fun setDynamicColor(value: Boolean) = setStartupPref(KEY_DYNAMIC_COLOR, value)
    suspend fun setColorStyleEnabled(value: Boolean) = setStartupPref(KEY_COLOR_STYLE, value)
    suspend fun setBottomNavBarStyle(value: BottomNavBarStyle) = setStartupPref(KEY_BOTTOM_NAV_BAR_STYLE, value.value)
    suspend fun setThemeMode(value: ThemeMode) = setStartupPref(KEY_THEME_MODE, value.value)
    suspend fun setAppFontScale(value: Float) = setStartupPref(KEY_APP_FONT_SCALE, value)
    suspend fun setAppFontFollowsSystem(value: Boolean) = setStartupPref(KEY_APP_FONT_FOLLOW_SYSTEM, value)
    suspend fun setAutoUpdate(value: Boolean) = setPref(KEY_AUTO_UPDATE, value)
    suspend fun setNovelDefaultTab(value: NovelDefaultTab) = setPref(KEY_NOVEL_DEFAULT_TAB, value.value)
    suspend fun setNovelDefaultLanguage(value: NovelLanguageFilter) = setPref(KEY_NOVEL_DEFAULT_LANGUAGE, value.value)
    suspend fun setViewerOrientation(value: ViewerOrientation) = setPref(KEY_VIEWER_ORIENTATION, value.value)
    suspend fun setViewerVolumeKeyPaging(value: Boolean) = setPref(KEY_VIEWER_VOLUME_KEY_PAGING, value)
    suspend fun setViewerTapPaging(value: Boolean) = setPref(KEY_VIEWER_TAP_PAGING, value)
    suspend fun setFollowSortMode(value: FollowSortMode) = setPref(KEY_FOLLOW_SORT_MODE, value.value)
    suspend fun setAppLanguage(value: String) = setStartupPref(KEY_APP_LANGUAGE, value)
    suspend fun setDisclaimerAcceptedVersion(value: Int) = setStartupPref(KEY_DISCLAIMER_ACCEPTED_VERSION, value)
    suspend fun setAppearanceSetupComplete(value: Boolean) = setStartupPref(KEY_APPEARANCE_SETUP_COMPLETE, value)

    // 首次向导不展示其余选项，不能将尚未读到的列数等偏好写回默认值。
    suspend fun completeInitialAppearanceSetup(appLanguage: String, themeMode: ThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[KEY_APP_LANGUAGE] = appLanguage
            prefs[KEY_THEME_MODE] = themeMode.value
            prefs[KEY_APPEARANCE_SETUP_COMPLETE] = true
        }
        openStartupMmkv(context)?.let { kv ->
            kv.encode(KEY_APP_LANGUAGE.name, appLanguage)
            kv.encode(KEY_THEME_MODE.name, themeMode.value)
            kv.encode(KEY_APPEARANCE_SETUP_COMPLETE.name, true)
        }
    }

    suspend fun applyAppearanceSetup(
        appLanguage: String,
        themeMode: ThemeMode,
        dynamicColor: Boolean,
        colorStyleEnabled: Boolean,
        bottomNavBarStyle: BottomNavBarStyle,
        illustCompactCard: Boolean,
        waterfallColumnsPortrait: Int,
        waterfallColumnsLandscape: Int,
    ) {
        val safePortrait = waterfallColumnsPortrait.takeIf { it == 0 || it in 2..6 } ?: 0
        val safeLandscape = waterfallColumnsLandscape.takeIf { it == 0 || it in 2..6 } ?: 0
        context.dataStore.edit { prefs ->
            prefs[KEY_APP_LANGUAGE] = appLanguage
            prefs[KEY_THEME_MODE] = themeMode.value
            prefs[KEY_DYNAMIC_COLOR] = dynamicColor
            prefs[KEY_COLOR_STYLE] = colorStyleEnabled
            prefs[KEY_BOTTOM_NAV_BAR_STYLE] = bottomNavBarStyle.value
            prefs[KEY_ILLUST_COMPACT_CARD] = illustCompactCard
            prefs[KEY_WATERFALL_COLUMNS_PORTRAIT] = safePortrait
            prefs[KEY_WATERFALL_COLUMNS_LANDSCAPE] = safeLandscape
        }
        openStartupMmkv(context)?.let { kv ->
            kv.encode(KEY_APP_LANGUAGE.name, appLanguage)
            kv.encode(KEY_THEME_MODE.name, themeMode.value)
            kv.encode(KEY_DYNAMIC_COLOR.name, dynamicColor)
            kv.encode(KEY_COLOR_STYLE.name, colorStyleEnabled)
            kv.encode(KEY_BOTTOM_NAV_BAR_STYLE.name, bottomNavBarStyle.value)
            kv.encode(KEY_ILLUST_COMPACT_CARD.name, illustCompactCard)
        }
    }

    suspend fun setOnboardingComplete(value: Boolean) = setStartupPref(KEY_ONBOARDING_COMPLETE, value)
    suspend fun setIllustDetailTourComplete(value: Boolean) = setPref(KEY_ILLUST_DETAIL_TOUR_COMPLETE, value)
    suspend fun setNovelDetailTourComplete(value: Boolean) = setPref(KEY_NOVEL_DETAIL_TOUR_COMPLETE, value)
    suspend fun setViewerGestureHintComplete(value: Boolean) = setPref(KEY_VIEWER_GESTURE_HINT_COMPLETE, value)
    suspend fun setReaderGestureHintComplete(value: Boolean) = setPref(KEY_READER_GESTURE_HINT_COMPLETE, value)
    suspend fun resetDetailTours() {
        context.dataStore.edit {
            it[KEY_ILLUST_DETAIL_TOUR_COMPLETE] = false
            it[KEY_NOVEL_DETAIL_TOUR_COMPLETE] = false
            it[KEY_VIEWER_GESTURE_HINT_COMPLETE] = false
            it[KEY_READER_GESTURE_HINT_COMPLETE] = false
        }
    }
    suspend fun setClipboardLinkPrompt(value: Boolean) = setPref(KEY_CLIPBOARD_LINK_PROMPT, value)
    suspend fun setUpdateChannel(value: UpdateChannel) = setPref(KEY_UPDATE_CHANNEL, value.value)
    suspend fun setHotTags(value: List<String>) = setPref(KEY_HOT_TAGS, value.joinToString("\n"))
    suspend fun setHotTagsUpdatedAt(value: Long) = setPref(KEY_HOT_TAGS_AT, value)
    suspend fun addMutedTag(tag: String) = editLineList(KEY_MUTED_TAGS, tag, add = true)
    suspend fun removeMutedTag(tag: String) = editLineList(KEY_MUTED_TAGS, tag, add = false)

    suspend fun clearMutedTags(): List<String> {
        var removed = emptyList<String>()
        context.dataStore.edit { prefs ->
            removed = prefs.remove(KEY_MUTED_TAGS).orEmpty().lines().filter(String::isNotBlank)
        }
        return removed
    }

    suspend fun restoreMutedTags(removed: List<String>) {
        // 清空和撤销之间可能新增标签，不能用旧快照覆盖。
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_MUTED_TAGS].orEmpty().lines()
            prefs[KEY_MUTED_TAGS] = (removed + current).filter(String::isNotBlank).distinct().joinToString("\n")
        }
    }

    suspend fun addBlockedTarget(type: String, id: Long) {
        context.dataStore.edit { it[KEY_BLOCKED_TARGETS] = (it[KEY_BLOCKED_TARGETS] ?: emptySet()) + "$type:$id" }
    }
    suspend fun removeBlockedTarget(type: String, id: Long) {
        context.dataStore.edit { it[KEY_BLOCKED_TARGETS] = (it[KEY_BLOCKED_TARGETS] ?: emptySet()) - "$type:$id" }
    }
    suspend fun addBlockedUser(userId: Long, name: String? = null) {
        if (userId > 0L) updateBlockedUser(userId, name.orEmpty().replace('\n', ' ').trim())
    }

    suspend fun removeBlockedUser(userId: Long) = updateBlockedUser(userId, null)

    private suspend fun updateBlockedUser(userId: Long, name: String?) {
        val id = userId.toString()
        val prefix = "$id|"
        context.dataStore.edit { prefs ->
            val entries = prefs[KEY_BLOCKED_USERS].orEmpty().filterNotTo(linkedSetOf()) {
                it == id || it.startsWith(prefix)
            }
            if (name != null) entries.add(prefix + name)
            prefs[KEY_BLOCKED_USERS] = entries
        }
    }

    suspend fun setAppLockEnabled(value: Boolean) = setStartupPref(KEY_APP_LOCK_ENABLED, value)
    suspend fun setPrivacyScreenEnabled(value: Boolean) = setStartupPref(KEY_PRIVACY_SCREEN_ENABLED, value)
    suspend fun setFilterSpamComments(value: Boolean) = setPref(KEY_FILTER_SPAM_COMMENTS, value)
    suspend fun addCommentFilterRule(rule: String) =
        editLineList(KEY_COMMENT_FILTER_RULES, rule, add = true, replaceNewlines = true)
    suspend fun removeCommentFilterRule(rule: String) = editLineList(KEY_COMMENT_FILTER_RULES, rule, add = false)
    suspend fun setSearchFilterSort(value: String) = setPref(KEY_SEARCH_SORT, value)
    suspend fun setSearchFilterTarget(value: String) = setPref(KEY_SEARCH_TARGET, value)
    suspend fun setSearchFilterBookmarkMin(value: Int) = setPref(KEY_SEARCH_BOOKMARK_MIN, value)
    suspend fun setSearchFilterKeywordUsers(value: Int) = setPref(KEY_SEARCH_KEYWORD_USERS, value)
    suspend fun setSearchFilterAiType(value: Int) = setPref(KEY_SEARCH_AI_TYPE, value)
    suspend fun setNovelExportDir(value: String) = setPref(KEY_NOVEL_EXPORT_DIR, value)
    suspend fun setNovelFileNameTemplate(value: String) = setPref(KEY_NOVEL_FILE_NAME_TEMPLATE, value)
    suspend fun setNovelFileNameTemplateSeries(value: String) = setPref(KEY_NOVEL_FILE_NAME_TEMPLATE_SERIES, value)
    suspend fun setHideR18(value: Boolean) = setPref(KEY_HIDE_R18, value)
    suspend fun setHideAi(value: Boolean) = setPref(KEY_HIDE_AI, value)
    suspend fun setDefaultBookmarkPrivate(value: Boolean) = setPref(KEY_DEFAULT_BOOKMARK_PRIVATE, value)
    suspend fun setDoubleTapBookmark(value: Boolean) = setPref(KEY_DOUBLE_TAP_BOOKMARK, value)
    suspend fun setSaucenaoApiKey(value: String) = setPref(KEY_SAUCENAO_API_KEY, value)
    suspend fun setWidgetSource(value: WidgetSource) = setPref(KEY_WIDGET_SOURCE, value.value)
    suspend fun setWidgetShowInfo(value: Boolean) = setPref(KEY_WIDGET_SHOW_INFO, value)
    suspend fun setAutoWallpaperEnabled(value: Boolean) = setPref(KEY_AUTO_WALLPAPER_ENABLED, value)
    suspend fun setAutoWallpaperSource(value: AutoWallpaperSource) = setPref(KEY_AUTO_WALLPAPER_SOURCE, value.value)
    suspend fun setAutoWallpaperTarget(value: AutoWallpaperTarget) = setPref(KEY_AUTO_WALLPAPER_TARGET, value.value)
    suspend fun setAutoWallpaperInterval(value: AutoWallpaperInterval) = setPref(KEY_AUTO_WALLPAPER_INTERVAL, value.value)
    suspend fun setAutoWallpaperWifiOnly(value: Boolean) = setPref(KEY_AUTO_WALLPAPER_WIFI_ONLY, value)

    /** 导出可跨设备迁移的偏好快照（排除登录凭证、设备本地路径与生物识别锁）。 */
    suspend fun exportBackupSnapshot(): PreferencesBackupSnapshot {
        val prefs = context.dataStore.data.first()
        return PreferencesBackupSnapshot(
            themeMode = prefs[KEY_THEME_MODE],
            dynamicColor = prefs[KEY_DYNAMIC_COLOR],
            colorStyleEnabled = prefs[KEY_COLOR_STYLE],
            bottomNavBarStyle = prefs[KEY_BOTTOM_NAV_BAR_STYLE],
            appFontScale = prefs[KEY_APP_FONT_SCALE],
            appFontFollowsSystem = prefs.appFontFollowsSystem(),
            appLanguage = prefs[KEY_APP_LANGUAGE],
            waterfallColumnsPortrait = prefs[KEY_WATERFALL_COLUMNS_PORTRAIT],
            waterfallColumnsLandscape = prefs[KEY_WATERFALL_COLUMNS_LANDSCAPE],
            illustCompactCard = prefs[KEY_ILLUST_COMPACT_CARD],
            thumbImageQuality = prefs[KEY_THUMB_IMAGE_QUALITY],
            detailImageQuality = prefs[KEY_DETAIL_IMAGE_QUALITY],
            imageCacheLimit = prefs[KEY_IMAGE_CACHE_LIMIT],
            hideR18 = prefs[KEY_HIDE_R18],
            hideAi = prefs[KEY_HIDE_AI],
            defaultBookmarkPrivate = prefs[KEY_DEFAULT_BOOKMARK_PRIVATE],
            doubleTapBookmark = prefs[KEY_DOUBLE_TAP_BOOKMARK],
            viewerOrientation = prefs[KEY_VIEWER_ORIENTATION],
            viewerVolumeKeyPaging = prefs[KEY_VIEWER_VOLUME_KEY_PAGING],
            viewerTapPaging = prefs[KEY_VIEWER_TAP_PAGING],
            followSortMode = prefs[KEY_FOLLOW_SORT_MODE],
            clipboardLinkPrompt = prefs[KEY_CLIPBOARD_LINK_PROMPT],
            novelDefaultTab = prefs[KEY_NOVEL_DEFAULT_TAB],
            novelDefaultLanguage = prefs[KEY_NOVEL_DEFAULT_LANGUAGE],
            autoUpdate = prefs[KEY_AUTO_UPDATE],
            updateChannel = prefs[KEY_UPDATE_CHANNEL],
            illustFolderByAuthor = prefs[KEY_ILLUST_FOLDER_BY_AUTHOR],
            illustFileNameTemplate = prefs[KEY_ILLUST_FILE_NAME_TEMPLATE],
            novelFileNameTemplate = prefs[KEY_NOVEL_FILE_NAME_TEMPLATE],
            novelFileNameTemplateSeries = prefs[KEY_NOVEL_FILE_NAME_TEMPLATE_SERIES],
            filterSpamComments = prefs[KEY_FILTER_SPAM_COMMENTS],
            commentFilterRules = prefs[KEY_COMMENT_FILTER_RULES]?.split("\n")?.filter(String::isNotBlank).orEmpty(),
            mutedTags = prefs[KEY_MUTED_TAGS]?.split("\n")?.filter(String::isNotBlank).orEmpty(),
            blockedTargets = prefs[KEY_BLOCKED_TARGETS]?.toList().orEmpty(),
            blockedUsers = prefs[KEY_BLOCKED_USERS]?.toList().orEmpty(),
            savedSearchesJson = prefs[KEY_SAVED_SEARCHES],
            widgetSource = prefs[KEY_WIDGET_SOURCE],
            widgetShowInfo = prefs[KEY_WIDGET_SHOW_INFO],
            autoWallpaperEnabled = prefs[KEY_AUTO_WALLPAPER_ENABLED],
            autoWallpaperSource = prefs[KEY_AUTO_WALLPAPER_SOURCE],
            autoWallpaperTarget = prefs[KEY_AUTO_WALLPAPER_TARGET],
            autoWallpaperInterval = prefs[KEY_AUTO_WALLPAPER_INTERVAL],
            autoWallpaperWifiOnly = prefs[KEY_AUTO_WALLPAPER_WIFI_ONLY],
            readerFontSize = prefs[KEY_FONT_SIZE],
            readerLineSpacing = prefs[KEY_LINE_HEIGHT],
            readerFontFamily = prefs[KEY_FONT_FAMILY],
            readerTheme = prefs[KEY_READER_THEME],
            readerPageMode = prefs[KEY_PAGE_MODE],
            readerDualPageMode = prefs[KEY_DUAL_PAGE],
            readerFontWeight = prefs[KEY_FONT_WEIGHT],
            readerChineseConvert = prefs[KEY_CHINESE_CONVERT],
            readerParagraphIndent = prefs[KEY_PARAGRAPH_INDENT],
            readerParagraphSpacing = prefs[KEY_PARAGRAPH_SPACING],
            readerLetterSpacing = prefs[KEY_LETTER_SPACING],
        )
    }

    /** 恢复偏好快照：普通开关按非空覆盖，屏蔽/过滤清单按并集合并防误丢现有规则。 */
    suspend fun importBackupSnapshot(snapshot: PreferencesBackupSnapshot) {
        val kv = openStartupMmkv(context)
        context.dataStore.edit { prefs ->
            snapshot.themeMode?.let {
                val safe = ThemeMode.from(it).value
                prefs[KEY_THEME_MODE] = safe
                kv?.encode(KEY_THEME_MODE.name, safe)
            }
            snapshot.dynamicColor?.let {
                prefs[KEY_DYNAMIC_COLOR] = it
                kv?.encode(KEY_DYNAMIC_COLOR.name, it)
            }
            snapshot.colorStyleEnabled?.let {
                prefs[KEY_COLOR_STYLE] = it
                kv?.encode(KEY_COLOR_STYLE.name, it)
            }
            snapshot.bottomNavBarStyle?.let {
                val safe = BottomNavBarStyle.from(it).value
                prefs[KEY_BOTTOM_NAV_BAR_STYLE] = safe
                kv?.encode(KEY_BOTTOM_NAV_BAR_STYLE.name, safe)
            }
            snapshot.appFontScale?.takeIf { it in PreferencesBackupSnapshot.APP_FONT_SCALE }?.let {
                prefs[KEY_APP_FONT_SCALE] = it
                kv?.encode(KEY_APP_FONT_SCALE.name, it)
            }
            snapshot.appFontFollowsSystem?.let {
                prefs[KEY_APP_FONT_FOLLOW_SYSTEM] = it
                kv?.encode(KEY_APP_FONT_FOLLOW_SYSTEM.name, it)
            }
            snapshot.appLanguage?.takeIf { it.isNotBlank() }?.let {
                prefs[KEY_APP_LANGUAGE] = it
                kv?.encode(KEY_APP_LANGUAGE.name, it)
            }
            snapshot.waterfallColumnsPortrait?.takeIf { it == 0 || it in 2..6 }?.let { prefs[KEY_WATERFALL_COLUMNS_PORTRAIT] = it }
            snapshot.waterfallColumnsLandscape?.takeIf { it == 0 || it in 2..6 }?.let { prefs[KEY_WATERFALL_COLUMNS_LANDSCAPE] = it }
            snapshot.illustCompactCard?.let {
                prefs[KEY_ILLUST_COMPACT_CARD] = it
                kv?.encode(KEY_ILLUST_COMPACT_CARD.name, it)
            }
            snapshot.thumbImageQuality?.let { prefs[KEY_THUMB_IMAGE_QUALITY] = ThumbImageQuality.from(it).value }
            snapshot.detailImageQuality?.let { prefs[KEY_DETAIL_IMAGE_QUALITY] = DetailImageQuality.from(it).value }
            snapshot.imageCacheLimit?.let {
                val safe = ImageCacheLimit.from(it).value
                prefs[KEY_IMAGE_CACHE_LIMIT] = safe
                kv?.encode(KEY_IMAGE_CACHE_LIMIT.name, safe)
            }
            snapshot.hideR18?.let { prefs[KEY_HIDE_R18] = it }
            snapshot.hideAi?.let { prefs[KEY_HIDE_AI] = it }
            snapshot.defaultBookmarkPrivate?.let { prefs[KEY_DEFAULT_BOOKMARK_PRIVATE] = it }
            snapshot.doubleTapBookmark?.let { prefs[KEY_DOUBLE_TAP_BOOKMARK] = it }
            snapshot.viewerOrientation?.let { prefs[KEY_VIEWER_ORIENTATION] = ViewerOrientation.from(it).value }
            snapshot.viewerVolumeKeyPaging?.let { prefs[KEY_VIEWER_VOLUME_KEY_PAGING] = it }
            snapshot.viewerTapPaging?.let { prefs[KEY_VIEWER_TAP_PAGING] = it }
            snapshot.followSortMode?.let { prefs[KEY_FOLLOW_SORT_MODE] = FollowSortMode.from(it).value }
            snapshot.clipboardLinkPrompt?.let { prefs[KEY_CLIPBOARD_LINK_PROMPT] = it }
            snapshot.novelDefaultTab?.let { prefs[KEY_NOVEL_DEFAULT_TAB] = NovelDefaultTab.from(it).value }
            snapshot.novelDefaultLanguage?.let { prefs[KEY_NOVEL_DEFAULT_LANGUAGE] = NovelLanguageFilter.from(it).value }
            snapshot.autoUpdate?.let { prefs[KEY_AUTO_UPDATE] = it }
            snapshot.updateChannel?.let { prefs[KEY_UPDATE_CHANNEL] = UpdateChannel.from(it).value }
            snapshot.illustFolderByAuthor?.let { prefs[KEY_ILLUST_FOLDER_BY_AUTHOR] = it }
            snapshot.illustFileNameTemplate?.takeIf { it.isNotBlank() }?.let { prefs[KEY_ILLUST_FILE_NAME_TEMPLATE] = it }
            snapshot.novelFileNameTemplate?.takeIf { it.isNotBlank() }?.let { prefs[KEY_NOVEL_FILE_NAME_TEMPLATE] = it }
            snapshot.novelFileNameTemplateSeries?.takeIf { it.isNotBlank() }?.let { prefs[KEY_NOVEL_FILE_NAME_TEMPLATE_SERIES] = it }
            snapshot.filterSpamComments?.let { prefs[KEY_FILTER_SPAM_COMMENTS] = it }
            snapshot.commentFilterRules?.filterNotNull()?.filter(String::isNotBlank)?.takeIf { it.isNotEmpty() }?.let { incoming ->
                val existing = prefs[KEY_COMMENT_FILTER_RULES]?.split("\n")?.map(String::trim)?.filter(String::isNotBlank).orEmpty()
                prefs[KEY_COMMENT_FILTER_RULES] = (existing + incoming.map(String::trim)).distinct().joinToString("\n")
            }
            snapshot.mutedTags?.filterNotNull()?.filter(String::isNotBlank)?.takeIf { it.isNotEmpty() }?.let { incoming ->
                val existing = prefs[KEY_MUTED_TAGS]?.split("\n")?.map(String::trim)?.filter(String::isNotBlank).orEmpty()
                prefs[KEY_MUTED_TAGS] = (existing + incoming.map(String::trim)).distinct().joinToString("\n")
            }
            snapshot.blockedTargets?.filterNotNull()?.filter(String::isNotBlank)?.takeIf { it.isNotEmpty() }?.let { incoming ->
                prefs[KEY_BLOCKED_TARGETS] = prefs[KEY_BLOCKED_TARGETS].orEmpty() + incoming
            }
            snapshot.blockedUsers?.filterNotNull()?.filter(String::isNotBlank)?.takeIf { it.isNotEmpty() }?.let { incoming ->
                val merged = LinkedHashMap<Long, String>()
                for (raw in prefs[KEY_BLOCKED_USERS].orEmpty() + incoming) {
                    val sep = raw.indexOf('|')
                    val id = (if (sep >= 0) raw.substring(0, sep) else raw).toLongOrNull() ?: continue
                    val name = if (sep >= 0) raw.substring(sep + 1) else ""
                    if (id !in merged || merged[id].isNullOrBlank()) merged[id] = name
                }
                prefs[KEY_BLOCKED_USERS] = merged.entries.mapTo(linkedSetOf()) { "${it.key}|${it.value}" }
            }
            snapshot.savedSearchesJson?.takeIf { it.isNotBlank() }?.let { prefs[KEY_SAVED_SEARCHES] = it }
            snapshot.saucenaoApiKey?.takeIf { it.isNotBlank() }?.let { prefs[KEY_SAUCENAO_API_KEY] = it }
            snapshot.widgetSource?.let { prefs[KEY_WIDGET_SOURCE] = WidgetSource.from(it).value }
            snapshot.widgetShowInfo?.let { prefs[KEY_WIDGET_SHOW_INFO] = it }
            snapshot.autoWallpaperEnabled?.let { prefs[KEY_AUTO_WALLPAPER_ENABLED] = it }
            snapshot.autoWallpaperSource?.let { prefs[KEY_AUTO_WALLPAPER_SOURCE] = AutoWallpaperSource.from(it).value }
            snapshot.autoWallpaperTarget?.let { prefs[KEY_AUTO_WALLPAPER_TARGET] = AutoWallpaperTarget.from(it).value }
            snapshot.autoWallpaperInterval?.let { prefs[KEY_AUTO_WALLPAPER_INTERVAL] = AutoWallpaperInterval.from(it).value }
            snapshot.autoWallpaperWifiOnly?.let { prefs[KEY_AUTO_WALLPAPER_WIFI_ONLY] = it }
            snapshot.readerFontSize?.takeIf { it in PreferencesBackupSnapshot.READER_FONT_SIZE }?.let { prefs[KEY_FONT_SIZE] = it }
            snapshot.readerLineSpacing?.takeIf { it in PreferencesBackupSnapshot.READER_LINE_SPACING }?.let { prefs[KEY_LINE_HEIGHT] = it }
            snapshot.readerFontFamily?.takeIf { it.isNotBlank() }?.let { prefs[KEY_FONT_FAMILY] = it }
            snapshot.readerTheme?.let { prefs[KEY_READER_THEME] = ReaderThemeMode.from(it).value }
            snapshot.readerPageMode?.let { prefs[KEY_PAGE_MODE] = ReaderPageMode.from(it).value }
            snapshot.readerDualPageMode?.let { prefs[KEY_DUAL_PAGE] = ReaderDualPageMode.from(it).value }
            snapshot.readerFontWeight?.takeIf { it in 100..900 }?.let { prefs[KEY_FONT_WEIGHT] = it }
            snapshot.readerChineseConvert?.takeIf { it in 0..2 }?.let { prefs[KEY_CHINESE_CONVERT] = it }
            snapshot.readerParagraphIndent?.takeIf { it in 0..4 }?.let { prefs[KEY_PARAGRAPH_INDENT] = it }
            snapshot.readerParagraphSpacing?.takeIf { it.isFinite() && it in 0f..2f }?.let { prefs[KEY_PARAGRAPH_SPACING] = it }
            snapshot.readerLetterSpacing?.takeIf { it.isFinite() && it in -0.5f..0.5f }?.let { prefs[KEY_LETTER_SPACING] = it }
        }
    }
    suspend fun setIllustFolderByAuthor(value: Boolean) = setPref(KEY_ILLUST_FOLDER_BY_AUTHOR, value)
    suspend fun setIllustFileNameTemplate(value: String) = setPref(KEY_ILLUST_FILE_NAME_TEMPLATE, value)
    suspend fun setNotificationPermissionPrompted(value: Boolean) = setPref(KEY_NOTIFICATION_PERMISSION_PROMPTED, value)
    suspend fun setWaterfallColumnsPortrait(value: Int) = setPref(KEY_WATERFALL_COLUMNS_PORTRAIT, value)
    suspend fun setWaterfallColumnsLandscape(value: Int) = setPref(KEY_WATERFALL_COLUMNS_LANDSCAPE, value)
    suspend fun setIllustCompactCard(value: Boolean) = setStartupPref(KEY_ILLUST_COMPACT_CARD, value)
    suspend fun setThumbImageQuality(value: ThumbImageQuality) = setPref(KEY_THUMB_IMAGE_QUALITY, value.value)
    suspend fun setDetailImageQuality(value: DetailImageQuality) = setPref(KEY_DETAIL_IMAGE_QUALITY, value.value)
    suspend fun setImageCacheLimit(value: ImageCacheLimit) = setStartupPref(KEY_IMAGE_CACHE_LIMIT, value.value)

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
        val KEY_DOUBLE_TAP_BOOKMARK = booleanPreferencesKey("double_tap_bookmark")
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
        val KEY_ILLUST_DETAIL_TOUR_COMPLETE = booleanPreferencesKey("illust_detail_tour_complete")
        val KEY_NOVEL_DETAIL_TOUR_COMPLETE = booleanPreferencesKey("novel_detail_tour_complete")
        val KEY_VIEWER_GESTURE_HINT_COMPLETE = booleanPreferencesKey("viewer_gesture_hint_complete")
        val KEY_READER_GESTURE_HINT_COMPLETE = booleanPreferencesKey("reader_gesture_hint_complete")
        val KEY_WATERFALL_COLUMNS_PORTRAIT = intPreferencesKey("waterfall_columns_portrait")
        val KEY_WATERFALL_COLUMNS_LANDSCAPE = intPreferencesKey("waterfall_columns_landscape")
        val KEY_THUMB_IMAGE_QUALITY = intPreferencesKey("thumb_image_quality")
        val KEY_DETAIL_IMAGE_QUALITY = intPreferencesKey("detail_image_quality")
        val KEY_WIDGET_SOURCE = intPreferencesKey("widget_source")
        val KEY_WIDGET_SHOW_INFO = booleanPreferencesKey("widget_show_info")
        val KEY_AUTO_WALLPAPER_ENABLED = booleanPreferencesKey("auto_wallpaper_enabled")
        val KEY_AUTO_WALLPAPER_SOURCE = intPreferencesKey("auto_wallpaper_source")
        val KEY_AUTO_WALLPAPER_TARGET = intPreferencesKey("auto_wallpaper_target")
        val KEY_AUTO_WALLPAPER_INTERVAL = intPreferencesKey("auto_wallpaper_interval")
        val KEY_AUTO_WALLPAPER_WIFI_ONLY = booleanPreferencesKey("auto_wallpaper_wifi_only")
    }
}
