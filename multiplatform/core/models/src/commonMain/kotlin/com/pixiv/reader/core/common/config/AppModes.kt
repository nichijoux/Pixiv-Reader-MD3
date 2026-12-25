package com.pixiv.reader.core.common.config

// 各枚举的 value 即 DataStore 持久化的裸 int，勿改既有编号；非法值经 from() 回退默认。

enum class ThemeMode(val value: Int, val preferenceName: String) {
    FOLLOW_SYSTEM(0, "system"),
    LIGHT(1, "light"),
    DARK(2, "dark");

    fun isDark(systemDark: Boolean) = when (this) {
        FOLLOW_SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun fromName(name: String?): ThemeMode = entries.firstOrNull { it.preferenceName == name } ?: FOLLOW_SYSTEM
        fun from(value: Int): ThemeMode = entries.firstOrNull { it.value == value } ?: FOLLOW_SYSTEM
    }
}

object AppFontScale {
    val portable = .5f..2f

    fun display(value: Float, minimum: Float = portable.start): Float =
        if (value.isFinite()) value.coerceIn(minimum, portable.endInclusive) else 1f

    // 系统字体保留平台的实时缩放，手动字号只限幅显示，不回写导入值。
    fun overrideOrNull(value: Float, followsSystem: Boolean): Float? =
        if (followsSystem) null else display(value)
}

enum class ViewerOrientation(val value: Int) {
    HORIZONTAL(0),
    VERTICAL(1),
    SEAMLESS(2);

    companion object {
        fun from(value: Int): ViewerOrientation =
            entries.firstOrNull { it.value == value } ?: HORIZONTAL
    }
}

enum class MangaContentType { MANGA, ILLUST, UGOIRA }

enum class NovelDefaultTab(val value: Int) {
    RECOMMEND(0),
    FOLLOW(1);

    companion object {
        fun from(value: Int): NovelDefaultTab =
            entries.firstOrNull { it.value == value } ?: RECOMMEND
    }
}

enum class NovelChannel {
    RECOMMEND, FOLLOW, WATCHLIST;

    fun filter(rules: FeedFilter) = if (this == RECOMMEND) rules else rules.withoutNovelLanguage()

    companion object {
        // 追更可在返回时恢复，旧偏好只定义了推荐和关注两种启动页。
        fun initial(saved: Int) = when (NovelDefaultTab.from(saved)) {
            NovelDefaultTab.RECOMMEND -> RECOMMEND
            NovelDefaultTab.FOLLOW -> FOLLOW
        }
    }
}

enum class NovelLanguageFilter(val value: Int) {
    ALL(0),
    CHINESE(1),
    JAPANESE(2);

    companion object {
        fun from(value: Int): NovelLanguageFilter =
            entries.firstOrNull { it.value == value } ?: ALL
    }
}

enum class ReaderPageMode(val value: Int) {
    SCROLL(0),
    PAGINATE(1),
    SIMULATION(2);

    companion object {
        fun from(value: Int): ReaderPageMode = entries.firstOrNull { it.value == value } ?: SCROLL
    }
}

/** 仅翻页与仿真模式生效，滑动模式恒为单列；横屏 = 视口宽 > 高，平板 = smallestScreenWidthDp >= 600。 */
enum class ReaderDualPageMode(val value: Int) {
    OFF(0),
    ALWAYS(1),
    LANDSCAPE(2),
    LANDSCAPE_OR_TABLET(3);

    companion object {
        fun from(value: Int): ReaderDualPageMode =
            entries.firstOrNull { it.value == value } ?: LANDSCAPE_OR_TABLET
    }
}

enum class ReaderThemeMode(val value: Int) {
    DAY(0),
    PAPER(1),
    NIGHT(2),
    DEEP_BLACK(3);

    companion object {
        fun from(value: Int): ReaderThemeMode = entries.firstOrNull { it.value == value } ?: PAPER
    }
}

enum class FollowSortMode(val value: Int) {
    FOLLOW_TIME(0),
    NAME_ASC(1),
    NAME_DESC(2),
    LATEST_WORK(3);

    companion object {
        fun from(value: Int): FollowSortMode =
            entries.firstOrNull { it.value == value } ?: FOLLOW_TIME
    }
}

enum class BottomNavBarStyle(val value: Int) {
    DOCKED(0),
    FLOATING_CAPSULE(1);

    companion object {
        fun from(value: Int): BottomNavBarStyle =
            entries.firstOrNull { it.value == value } ?: DOCKED
    }
}

enum class UpdateChannel(val value: Int) {
    STABLE(0),
    PRERELEASE(1);

    companion object {
        fun from(value: Int): UpdateChannel =
            entries.firstOrNull { it.value == value } ?: STABLE
    }
}

enum class ThumbImageQuality(val value: Int) {
    MEDIUM(0),
    LARGE(1);

    companion object {
        fun from(value: Int): ThumbImageQuality =
            entries.firstOrNull { it.value == value } ?: MEDIUM
    }
}

enum class DetailImageQuality(val value: Int) {
    LARGE(0),
    ORIGINAL_WIFI(1),
    ORIGINAL(2);

    companion object {
        fun from(value: Int): DetailImageQuality =
            entries.firstOrNull { it.value == value } ?: LARGE
    }
}

enum class ImageCacheLimit(val value: Int, val bytes: Long) {
    MB_256(0, 256L * 1024L * 1024L),
    MB_512(1, 512L * 1024L * 1024L),
    GB_1(2, 1024L * 1024L * 1024L),
    GB_2(3, 2048L * 1024L * 1024L);

    companion object {
        fun from(value: Int): ImageCacheLimit =
            entries.firstOrNull { it.value == value } ?: MB_256
    }
}

enum class WidgetSource(val value: Int) {
    DAILY_RANKING(0),
    RECOMMENDED(1),
    FOLLOW_NEW(2),
    MY_BOOKMARKS(3);

    companion object {
        fun from(value: Int): WidgetSource =
            entries.firstOrNull { it.value == value } ?: DAILY_RANKING
    }
}

enum class AutoWallpaperSource(val value: Int) {
    DAILY_RANKING(0),
    RECOMMENDED(1),
    MY_BOOKMARKS(2);

    companion object {
        fun from(value: Int): AutoWallpaperSource =
            entries.firstOrNull { it.value == value } ?: DAILY_RANKING
    }
}

enum class AutoWallpaperTarget(val value: Int) {
    BOTH(0),
    HOME(1),
    LOCK(2);

    companion object {
        fun from(value: Int): AutoWallpaperTarget =
            entries.firstOrNull { it.value == value } ?: BOTH
    }
}

enum class AutoWallpaperInterval(val value: Int, val hours: Long) {
    HOURS_6(0, 6L),
    HOURS_12(1, 12L),
    HOURS_24(2, 24L);

    val milliseconds get() = hours * 3_600_000L

    fun remainingMillis(last: Long, now: Long): Long = when {
        last <= 0 -> 0
        now < last -> milliseconds
        else -> (milliseconds - (now - last)).coerceAtLeast(0)
    }

    companion object {
        fun from(value: Int): AutoWallpaperInterval =
            entries.firstOrNull { it.value == value } ?: HOURS_24
    }
}
