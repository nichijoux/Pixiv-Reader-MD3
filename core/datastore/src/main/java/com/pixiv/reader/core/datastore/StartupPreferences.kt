package com.pixiv.reader.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pixiv.reader.core.common.config.AppFontScale
import com.pixiv.reader.core.common.config.AppLanguage
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.ImageCacheLimit
import com.pixiv.reader.core.common.config.ThemeMode
import com.tencent.mmkv.MMKV
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

// 启动读与运行期监听共用同一个实例；文件损坏时统一恢复为默认偏好。
internal val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pixiv_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

internal val KEY_APP_LANGUAGE = stringPreferencesKey("app_language")
internal val KEY_DISCLAIMER_ACCEPTED_VERSION = intPreferencesKey("disclaimer_accepted_version")
internal val KEY_APPEARANCE_SETUP_COMPLETE = booleanPreferencesKey("appearance_setup_complete")
internal val KEY_ONBOARDING_COMPLETE = booleanPreferencesKey("onboarding_complete")
internal val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
internal val KEY_COLOR_STYLE = booleanPreferencesKey("color_style_enabled")
internal val KEY_BOTTOM_NAV_BAR_STYLE = intPreferencesKey("bottom_nav_bar_style")
internal val KEY_ILLUST_COMPACT_CARD = booleanPreferencesKey("illust_compact_card")
internal val KEY_THEME_MODE = intPreferencesKey("theme_mode")
internal val KEY_APP_FONT_SCALE = floatPreferencesKey("app_font_scale")
internal val KEY_APP_FONT_FOLLOW_SYSTEM = booleanPreferencesKey("app_font_follow_system")
internal val KEY_APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
internal val KEY_PRIVACY_SCREEN_ENABLED = booleanPreferencesKey("privacy_screen_enabled")
internal val KEY_IMAGE_CACHE_LIMIT = intPreferencesKey("image_cache_limit")

internal fun Preferences.appFontFollowsSystem(): Boolean =
    this[KEY_APP_FONT_FOLLOW_SYSTEM] ?: !contains(KEY_APP_FONT_SCALE)

/** 冷启动首帧同步偏好快照：避免首帧先渲染默认主题/底栏再异步闪切。 */
data class StartupPrefs(
    val appLanguage: String = AppLanguage.SYSTEM,
    val disclaimerAcceptedVersion: Int = 0,
    /** null 表示尚未完成首次老用户归类，避免在无会话上下文的冷启动读取期提前固化为 false。 */
    val appearanceSetupComplete: Boolean? = null,
    val onboardingComplete: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.FOLLOW_SYSTEM,
    val dynamicColor: Boolean = true,
    val colorStyleEnabled: Boolean = false,
    val bottomNavBarStyle: BottomNavBarStyle = BottomNavBarStyle.DOCKED,
    val illustCompactCard: Boolean = false,
    val appFontScale: Float = 1f,
    val appFontFollowsSystem: Boolean = true,
    val appLockEnabled: Boolean = false,
    val privacyScreenEnabled: Boolean = false,
    val imageCacheLimit: ImageCacheLimit = ImageCacheLimit.MB_256,
)

private const val STARTUP_MMKV_ID = "pixiv_startup_prefs"
private const val MK_MIGRATED = "startup_migrated_v2"

// 首次迁移或原生库不可用时回退到 DataStore。
internal fun openStartupMmkv(context: Context): MMKV? = runCatching {
    if (MMKV.getRootDir().isNullOrEmpty()) {
        MMKV.initialize(context.applicationContext ?: context)
    }
    MMKV.mmkvWithID(STARTUP_MMKV_ID)
}.getOrNull()

private fun writeStartupSnapshotToMmkv(kv: MMKV, s: StartupPrefs) {
    kv.encode(KEY_APP_LANGUAGE.name, s.appLanguage)
    kv.encode(KEY_DISCLAIMER_ACCEPTED_VERSION.name, s.disclaimerAcceptedVersion)
    s.appearanceSetupComplete?.let { kv.encode(KEY_APPEARANCE_SETUP_COMPLETE.name, it) }
    kv.encode(KEY_ONBOARDING_COMPLETE.name, s.onboardingComplete)
    kv.encode(KEY_THEME_MODE.name, s.themeMode.value)
    kv.encode(KEY_DYNAMIC_COLOR.name, s.dynamicColor)
    kv.encode(KEY_COLOR_STYLE.name, s.colorStyleEnabled)
    kv.encode(KEY_BOTTOM_NAV_BAR_STYLE.name, s.bottomNavBarStyle.value)
    kv.encode(KEY_ILLUST_COMPACT_CARD.name, s.illustCompactCard)
    kv.encode(KEY_APP_FONT_SCALE.name, s.appFontScale)
    kv.encode(KEY_APP_FONT_FOLLOW_SYSTEM.name, s.appFontFollowsSystem)
    kv.encode(KEY_APP_LOCK_ENABLED.name, s.appLockEnabled)
    kv.encode(KEY_PRIVACY_SCREEN_ENABLED.name, s.privacyScreenEnabled)
    kv.encode(KEY_IMAGE_CACHE_LIMIT.name, s.imageCacheLimit.value)
    kv.encode(MK_MIGRATED, true)
}

/** 供 MainActivity 首帧一次性同步读取启动偏好（命中 MMKV 时零阻塞）。 */
fun readStartupPrefsSync(context: Context): StartupPrefs {
    val kv = openStartupMmkv(context)
    if (kv != null && kv.decodeBool(MK_MIGRATED, false)) {
        return StartupPrefs(
            appLanguage = AppLanguage.from(kv.decodeString(KEY_APP_LANGUAGE.name, AppLanguage.SYSTEM)),
            disclaimerAcceptedVersion = kv.decodeInt(KEY_DISCLAIMER_ACCEPTED_VERSION.name, 0),
            appearanceSetupComplete = if (kv.containsKey(KEY_APPEARANCE_SETUP_COMPLETE.name)) {
                kv.decodeBool(KEY_APPEARANCE_SETUP_COMPLETE.name, false)
            } else {
                null
            },
            onboardingComplete = kv.decodeBool(KEY_ONBOARDING_COMPLETE.name, false),
            themeMode = ThemeMode.from(kv.decodeInt(KEY_THEME_MODE.name, ThemeMode.FOLLOW_SYSTEM.value)),
            dynamicColor = kv.decodeBool(KEY_DYNAMIC_COLOR.name, true),
            colorStyleEnabled = kv.decodeBool(KEY_COLOR_STYLE.name, false),
            bottomNavBarStyle = BottomNavBarStyle.from(kv.decodeInt(KEY_BOTTOM_NAV_BAR_STYLE.name, BottomNavBarStyle.DOCKED.value)),
            illustCompactCard = kv.decodeBool(KEY_ILLUST_COMPACT_CARD.name, false),
            appFontScale = AppFontScale.display(kv.decodeFloat(KEY_APP_FONT_SCALE.name, 1f)),
            appFontFollowsSystem = kv.decodeBool(KEY_APP_FONT_FOLLOW_SYSTEM.name, true),
            appLockEnabled = kv.decodeBool(KEY_APP_LOCK_ENABLED.name, false),
            privacyScreenEnabled = kv.decodeBool(KEY_PRIVACY_SCREEN_ENABLED.name, false),
            imageCacheLimit = ImageCacheLimit.from(kv.decodeInt(KEY_IMAGE_CACHE_LIMIT.name, ImageCacheLimit.MB_256.value)),
        )
    }
    val prefs = runBlocking { context.dataStore.data.first() }
    val snapshot = StartupPrefs(
        appLanguage = AppLanguage.from(prefs[KEY_APP_LANGUAGE]),
        disclaimerAcceptedVersion = prefs[KEY_DISCLAIMER_ACCEPTED_VERSION] ?: 0,
        appearanceSetupComplete = prefs[KEY_APPEARANCE_SETUP_COMPLETE],
        onboardingComplete = prefs[KEY_ONBOARDING_COMPLETE] ?: false,
        themeMode = ThemeMode.from(prefs[KEY_THEME_MODE] ?: ThemeMode.FOLLOW_SYSTEM.value),
        dynamicColor = prefs[KEY_DYNAMIC_COLOR] ?: true,
        colorStyleEnabled = prefs[KEY_COLOR_STYLE] ?: false,
        bottomNavBarStyle = BottomNavBarStyle.from(prefs[KEY_BOTTOM_NAV_BAR_STYLE] ?: BottomNavBarStyle.DOCKED.value),
        illustCompactCard = prefs[KEY_ILLUST_COMPACT_CARD] ?: false,
        appFontScale = AppFontScale.display(prefs[KEY_APP_FONT_SCALE] ?: 1f),
        appFontFollowsSystem = prefs.appFontFollowsSystem(),
        appLockEnabled = prefs[KEY_APP_LOCK_ENABLED] ?: false,
        privacyScreenEnabled = prefs[KEY_PRIVACY_SCREEN_ENABLED] ?: false,
        imageCacheLimit = ImageCacheLimit.from(prefs[KEY_IMAGE_CACHE_LIMIT] ?: ImageCacheLimit.MB_256.value),
    )
    kv?.let { writeStartupSnapshotToMmkv(it, snapshot) }
    return snapshot
}

/** 供 MainActivity.attachBaseContext 在 Hilt 装配前调用；优先命中 MMKV 镜像，零磁盘阻塞。 */
fun readAppLanguageSync(context: Context): String {
    val kv = openStartupMmkv(context)
    if (kv != null && kv.decodeBool(MK_MIGRATED, false)) {
        return AppLanguage.from(kv.decodeString(KEY_APP_LANGUAGE.name, AppLanguage.SYSTEM))
    }
    return readStartupPrefsSync(context).appLanguage
}
