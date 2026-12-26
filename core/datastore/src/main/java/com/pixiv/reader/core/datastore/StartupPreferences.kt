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

data class DeviceSettings(
    val values: SettingsSnapshot = SettingsSnapshot(),
    val appLockEnabled: Boolean = false,
    val privacyScreenEnabled: Boolean = false,
    val novelExportDir: String = "",
)

data class StartupPrefs(
    val device: DeviceSettings,
    val disclaimerAcceptedVersion: Int,
    // 尚未区分新老用户时保留空值，等会话就绪再决定是否显示向导。
    val appearanceSetupComplete: Boolean?,
    val onboardingComplete: Boolean,
)

internal fun Preferences.appearance() = PreferencesBackupSnapshot(
    appLanguage = this[KEY_APP_LANGUAGE],
    themeMode = this[KEY_THEME_MODE],
    dynamicColor = this[KEY_DYNAMIC_COLOR],
    colorStyleEnabled = this[KEY_COLOR_STYLE],
    bottomNavBarStyle = this[KEY_BOTTOM_NAV_BAR_STYLE],
    illustCompactCard = this[KEY_ILLUST_COMPACT_CARD],
    appFontScale = this[KEY_APP_FONT_SCALE],
    appFontFollowsSystem = appFontFollowsSystem(),
    imageCacheLimit = this[KEY_IMAGE_CACHE_LIMIT],
)

internal fun Preferences.startup() = StartupPrefs(
    device = DeviceSettings(
        values = SettingsSnapshot(appearance()),
        appLockEnabled = this[KEY_APP_LOCK_ENABLED] ?: false,
        privacyScreenEnabled = this[KEY_PRIVACY_SCREEN_ENABLED] ?: false,
    ),
    disclaimerAcceptedVersion = this[KEY_DISCLAIMER_ACCEPTED_VERSION] ?: 0,
    appearanceSetupComplete = this[KEY_APPEARANCE_SETUP_COMPLETE],
    onboardingComplete = this[KEY_ONBOARDING_COMPLETE] ?: false,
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

internal fun writeStartupSnapshotToMmkv(kv: MMKV, s: StartupPrefs) {
    val settings = s.device.values
    kv.encode(KEY_APP_LANGUAGE.name, settings.language)
    kv.encode(KEY_DISCLAIMER_ACCEPTED_VERSION.name, s.disclaimerAcceptedVersion)
    s.appearanceSetupComplete?.let { kv.encode(KEY_APPEARANCE_SETUP_COMPLETE.name, it) }
    kv.encode(KEY_ONBOARDING_COMPLETE.name, s.onboardingComplete)
    kv.encode(KEY_THEME_MODE.name, settings.theme.value)
    kv.encode(KEY_DYNAMIC_COLOR.name, settings.dynamicColor)
    kv.encode(KEY_COLOR_STYLE.name, settings.colorful)
    kv.encode(KEY_BOTTOM_NAV_BAR_STYLE.name, settings.navigation.value)
    kv.encode(KEY_ILLUST_COMPACT_CARD.name, settings.display.compactCard)
    kv.encode(KEY_APP_FONT_SCALE.name, settings.fontScale)
    kv.encode(KEY_APP_FONT_FOLLOW_SYSTEM.name, settings.followSystem)
    kv.encode(KEY_APP_LOCK_ENABLED.name, s.device.appLockEnabled)
    kv.encode(KEY_PRIVACY_SCREEN_ENABLED.name, s.device.privacyScreenEnabled)
    kv.encode(KEY_IMAGE_CACHE_LIMIT.name, settings.cacheLimit.value)
    kv.encode(MK_MIGRATED, true)
}

/** 供 MainActivity 首帧一次性同步读取启动偏好（命中 MMKV 时零阻塞）。 */
fun readStartupPrefsSync(context: Context): StartupPrefs {
    val kv = openStartupMmkv(context)
    if (kv != null && kv.decodeBool(MK_MIGRATED, false)) {
        return StartupPrefs(
            device = DeviceSettings(
                values = SettingsSnapshot(PreferencesBackupSnapshot(
                    appLanguage = kv.decodeString(KEY_APP_LANGUAGE.name, AppLanguage.SYSTEM),
                    themeMode = kv.decodeInt(KEY_THEME_MODE.name, ThemeMode.FOLLOW_SYSTEM.value),
                    dynamicColor = kv.decodeBool(KEY_DYNAMIC_COLOR.name, true),
                    colorStyleEnabled = kv.decodeBool(KEY_COLOR_STYLE.name, false),
                    bottomNavBarStyle = kv.decodeInt(KEY_BOTTOM_NAV_BAR_STYLE.name, BottomNavBarStyle.DOCKED.value),
                    illustCompactCard = kv.decodeBool(KEY_ILLUST_COMPACT_CARD.name, false),
                    appFontScale = kv.decodeFloat(KEY_APP_FONT_SCALE.name, 1f),
                    appFontFollowsSystem = kv.decodeBool(KEY_APP_FONT_FOLLOW_SYSTEM.name, true),
                    imageCacheLimit = kv.decodeInt(KEY_IMAGE_CACHE_LIMIT.name, ImageCacheLimit.MB_256.value),
                )),
                appLockEnabled = kv.decodeBool(KEY_APP_LOCK_ENABLED.name, false),
                privacyScreenEnabled = kv.decodeBool(KEY_PRIVACY_SCREEN_ENABLED.name, false),
            ),
            disclaimerAcceptedVersion = kv.decodeInt(KEY_DISCLAIMER_ACCEPTED_VERSION.name, 0),
            appearanceSetupComplete = if (kv.containsKey(KEY_APPEARANCE_SETUP_COMPLETE.name)) {
                kv.decodeBool(KEY_APPEARANCE_SETUP_COMPLETE.name, false)
            } else {
                null
            },
            onboardingComplete = kv.decodeBool(KEY_ONBOARDING_COMPLETE.name, false),
        )
    }
    val snapshot = runBlocking { context.dataStore.data.first() }.startup()
    kv?.let { writeStartupSnapshotToMmkv(it, snapshot) }
    return snapshot
}

/** 供 MainActivity.attachBaseContext 在 Hilt 装配前调用；优先命中 MMKV 镜像，零磁盘阻塞。 */
fun readAppLanguageSync(context: Context): String {
    val kv = openStartupMmkv(context)
    if (kv != null && kv.decodeBool(MK_MIGRATED, false)) {
        return AppLanguage.from(kv.decodeString(KEY_APP_LANGUAGE.name, AppLanguage.SYSTEM))
    }
    return readStartupPrefsSync(context).device.values.language
}
