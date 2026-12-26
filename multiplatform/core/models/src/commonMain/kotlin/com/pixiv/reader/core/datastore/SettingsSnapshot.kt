package com.pixiv.reader.core.datastore

import com.pixiv.reader.core.download.IllustDownloadConfig
import com.pixiv.reader.core.common.model.WallpaperPlan
import com.pixiv.reader.core.common.config.*
import com.pixiv.reader.core.common.format.IllustFileNameTemplate
import com.pixiv.reader.core.common.format.NovelFileNameTemplate

// 页面和 v1 导入共用稀疏更新。null 表示保留当前值，不能把其他控件上次读到的值写回。
fun PreferencesBackupSnapshot.validated() = copy(
    appLanguage = appLanguage?.takeIf(String::isNotBlank)?.let(AppLanguage::from),
    themeMode = themeMode?.let { ThemeMode.from(it).value },
    bottomNavBarStyle = bottomNavBarStyle?.let { BottomNavBarStyle.from(it).value },
    appFontScale = appFontScale?.takeIf { it in PreferencesBackupSnapshot.APP_FONT_SCALE },
    waterfallColumnsPortrait = waterfallColumnsPortrait?.takeIf { IllustDisplayConfig.columnsOrAuto(it) == it },
    waterfallColumnsLandscape = waterfallColumnsLandscape?.takeIf { IllustDisplayConfig.columnsOrAuto(it) == it },
    thumbImageQuality = thumbImageQuality?.let { ThumbImageQuality.from(it).value },
    detailImageQuality = detailImageQuality?.let { DetailImageQuality.from(it).value },
    imageCacheLimit = imageCacheLimit?.let { ImageCacheLimit.from(it).value },
    viewerOrientation = viewerOrientation?.let { ViewerOrientation.from(it).value },
    followSortMode = followSortMode?.let { FollowSortMode.from(it).value },
    novelDefaultTab = novelDefaultTab?.let { NovelDefaultTab.from(it).value },
    novelDefaultLanguage = novelDefaultLanguage?.let { NovelLanguageFilter.from(it).value },
    updateChannel = updateChannel?.let { UpdateChannel.from(it).value },
    illustFileNameTemplate = illustFileNameTemplate?.takeIf { it.isNotBlank() },
    novelFileNameTemplate = novelFileNameTemplate?.takeIf { it.isNotBlank() },
    novelFileNameTemplateSeries = novelFileNameTemplateSeries?.takeIf { it.isNotBlank() },
    widgetSource = widgetSource?.let { WidgetSource.from(it).value },
    autoWallpaperSource = autoWallpaperSource?.let { AutoWallpaperSource.from(it).value },
    autoWallpaperTarget = autoWallpaperTarget?.let { AutoWallpaperTarget.from(it).value },
    autoWallpaperInterval = autoWallpaperInterval?.let { AutoWallpaperInterval.from(it).value },
    readerFontSize = readerFontSize?.takeIf { it in PreferencesBackupSnapshot.READER_FONT_SIZE },
    readerLineSpacing = readerLineSpacing?.takeIf { it in PreferencesBackupSnapshot.READER_LINE_SPACING },
    readerFontFamily = readerFontFamily?.takeIf { it.isNotBlank() },
    readerTheme = readerTheme?.let { ReaderThemeMode.from(it).value },
    readerPageMode = readerPageMode?.let { ReaderPageMode.from(it).value },
    readerDualPageMode = readerDualPageMode?.let { ReaderDualPageMode.from(it).value },
    readerFontWeight = readerFontWeight?.takeIf { it in 100..900 },
    readerChineseConvert = readerChineseConvert?.takeIf { it in 0..2 },
    readerParagraphIndent = readerParagraphIndent?.takeIf { it in 0..4 },
    readerParagraphSpacing = readerParagraphSpacing?.takeIf { it.isFinite() && it in 0f..2f },
    readerLetterSpacing = readerLetterSpacing?.takeIf { it.isFinite() && it in -0.5f..0.5f },
)

data class DeviceSettings(
    val values: SettingsSnapshot = SettingsSnapshot(),
    val appLockEnabled: Boolean = false,
    val privacyScreenEnabled: Boolean = false,
    val novelExportDir: String = "",
    val local: LocalFilters = LocalFilters(),
)

data class SettingsSnapshot(private val fields: PreferencesBackupSnapshot = PreferencesBackupSnapshot()) {
    val language = AppLanguage.from(fields.appLanguage)
    val theme = ThemeMode.from(fields.themeMode ?: ThemeMode.FOLLOW_SYSTEM.value)
    val dynamicColor = fields.dynamicColor ?: true
    val colorful = fields.colorStyleEnabled ?: false
    val navigation = BottomNavBarStyle.from(fields.bottomNavBarStyle ?: BottomNavBarStyle.DOCKED.value)
    val fontScale = AppFontScale.display(fields.appFontScale ?: 1f)
    val followSystem = fields.appFontFollowsSystem ?: (fields.appFontScale == null)
    val fontOverride = AppFontScale.overrideOrNull(fontScale, followSystem)

    val display = IllustDisplayConfig.fromPreferences(
        portrait = fields.waterfallColumnsPortrait ?: 0,
        landscape = fields.waterfallColumnsLandscape ?: 0,
        compact = fields.illustCompactCard ?: false,
        thumb = fields.thumbImageQuality ?: ThumbImageQuality.MEDIUM.value,
        detail = fields.detailImageQuality ?: DetailImageQuality.LARGE.value,
        doubleTap = fields.doubleTapBookmark ?: true,
    )
    val novelTab = NovelDefaultTab.from(fields.novelDefaultTab ?: NovelDefaultTab.RECOMMEND.value)
    val novelLanguage = NovelLanguageFilter.from(fields.novelDefaultLanguage ?: NovelLanguageFilter.ALL.value)
    val orientation = ViewerOrientation.from(fields.viewerOrientation ?: ViewerOrientation.HORIZONTAL.value)
    val volumePaging = fields.viewerVolumeKeyPaging ?: false
    val tapPaging = fields.viewerTapPaging ?: false
    val privateBookmarks = fields.defaultBookmarkPrivate ?: false
    val followSort = FollowSortMode.from(fields.followSortMode ?: FollowSortMode.FOLLOW_TIME.value)
    val clipboardPrompt = fields.clipboardLinkPrompt ?: true
    val hideAdult = fields.hideR18 ?: false
    val hideAi = fields.hideAi ?: false

    val cacheLimit = ImageCacheLimit.from(fields.imageCacheLimit ?: ImageCacheLimit.MB_256.value)
    val folderByAuthor = fields.illustFolderByAuthor ?: false
    val imageTemplate = fields.illustFileNameTemplate.orEmpty().ifBlank { IllustFileNameTemplate.DEFAULT }
    val novelTemplate = fields.novelFileNameTemplate.orEmpty().ifBlank { NovelFileNameTemplate.DEFAULT_SINGLE }
    val seriesTemplate = fields.novelFileNameTemplateSeries.orEmpty().ifBlank { NovelFileNameTemplate.DEFAULT_SERIES }

    val wallpaperEnabled = fields.autoWallpaperEnabled ?: false
    val wallpaperSource = AutoWallpaperSource.from(fields.autoWallpaperSource ?: AutoWallpaperSource.DAILY_RANKING.value)
    val wallpaperTarget = AutoWallpaperTarget.from(fields.autoWallpaperTarget ?: AutoWallpaperTarget.BOTH.value)
    val wallpaperInterval = AutoWallpaperInterval.from(fields.autoWallpaperInterval ?: AutoWallpaperInterval.HOURS_24.value)
    val wallpaperUnmetered = fields.autoWallpaperWifiOnly ?: true
    val widgetSource = WidgetSource.from(fields.widgetSource ?: WidgetSource.DAILY_RANKING.value)
    val widgetShowInfo = fields.widgetShowInfo ?: true
    val autoUpdate = fields.autoUpdate ?: true
    val updateChannel = UpdateChannel.from(fields.updateChannel ?: UpdateChannel.STABLE.value)
    val spamFilter = fields.filterSpamComments ?: false

    fun viewer(unmetered: Boolean) = ViewerSettings(
        orientation, tapPaging, volumePaging, display.copy(isUnmeteredNetwork = unmetered),
    )

    val imageDownload get() = IllustDownloadConfig(folderByAuthor, imageTemplate)

    fun feedFilter(local: LocalFilters) = FeedFilter(
        content = ContentFilterConfig(hideAdult, hideAi),
        mutedTags = FeedFilter.normalizedTags(local.tags.asSequence()),
        blockedUsers = local.users.keys.filterTo(mutableSetOf()) { it > 0L },
        language = novelLanguage,
        blockedWorks = local.works,
    )

    fun wallpaperPlan(uid: Long, generation: Long, local: LocalFilters): WallpaperPlan? {
        if (!wallpaperEnabled) return null
        return WallpaperPlan(
            uid, generation, wallpaperSource, wallpaperTarget, wallpaperInterval, wallpaperUnmetered,
            feedFilter(local).withoutNovelLanguage(),
        )
    }
}

data class ViewerSettings(
    val orientation: ViewerOrientation,
    val tapPaging: Boolean,
    val volumePaging: Boolean,
    val display: IllustDisplayConfig,
)

data class CommentFilters(val blocked: Set<Long>, val spam: Boolean, val rules: List<String>)

fun LocalFilters.commentFilters(filterSpam: Boolean) = CommentFilters(users.keys, filterSpam, commentRules)

fun PreferencesBackupSnapshot.readerSettings(
    brightness: Float,
    followSystem: Boolean,
    manualBrightness: Float = if (brightness < 1f) brightness else .7f,
    fontPath: String = "",
    legacyLineHeight: Boolean = false,
) = ReaderPrefsState(
    fontSize = readerFontSize ?: ReaderTypography.SIZE.toFloat(),
    lineHeight = ReaderTypography.lineSpacing(readerLineSpacing ?: ReaderTypography.LINE, legacyLineHeight),
    fontFamily = readerFontFamily ?: ReaderTypography.FAMILY,
    readerTheme = ReaderThemeMode.from(readerTheme ?: ReaderThemeMode.PAPER.value),
    pageMode = ReaderPageMode.from(readerPageMode ?: ReaderPageMode.SCROLL.value),
    dualPageMode = ReaderDualPageMode.from(readerDualPageMode ?: ReaderDualPageMode.LANDSCAPE_OR_TABLET.value),
    fontWeight = readerFontWeight ?: ReaderTypography.WEIGHT,
    paragraphIndent = readerParagraphIndent ?: ReaderTypography.INDENT,
    paragraphSpacing = readerParagraphSpacing ?: ReaderTypography.PARAGRAPH,
    letterSpacing = readerLetterSpacing ?: ReaderTypography.LETTER,
    chineseConvert = readerChineseConvert ?: 0,
    volumeKeyPaging = viewerVolumeKeyPaging ?: false,
    appLanguage = AppLanguage.from(appLanguage),
    brightness = brightness,
    manualBrightness = manualBrightness,
    followSystem = followSystem,
    customFontPath = fontPath,
)

// 不把限幅后的显示值写回未编辑的字段，尤其是旧版行高与导入的小数字号。
class ReaderUpdate(old: ReaderPrefsState, edit: ReaderEdit) {
    val reset = edit === ReaderEdit.ResetTypography
    val next = edit.apply(old)
    val changes = with(next) {
        PreferencesBackupSnapshot(
            readerFontSize = fontSize.takeIf { reset || it != old.fontSize },
            readerLineSpacing = lineHeight.takeIf { reset || it != old.lineHeight },
            readerFontFamily = fontFamily.takeIf { reset || it != old.fontFamily },
            readerTheme = readerTheme.takeIf { it != old.readerTheme }?.value,
            readerPageMode = pageMode.takeIf { it != old.pageMode }?.value,
            readerDualPageMode = dualPageMode.takeIf { reset || it != old.dualPageMode }?.value,
            readerFontWeight = fontWeight.takeIf { reset || it != old.fontWeight },
            readerChineseConvert = chineseConvert.takeIf { it != old.chineseConvert },
            readerParagraphIndent = paragraphIndent.takeIf { reset || it != old.paragraphIndent },
            readerParagraphSpacing = paragraphSpacing.takeIf { reset || it != old.paragraphSpacing },
            readerLetterSpacing = letterSpacing.takeIf { reset || it != old.letterSpacing },
            viewerVolumeKeyPaging = volumeKeyPaging.takeIf { it != old.volumeKeyPaging },
        )
    }
}
