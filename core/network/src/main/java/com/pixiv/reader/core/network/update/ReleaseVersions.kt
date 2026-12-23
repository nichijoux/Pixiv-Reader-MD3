package com.pixiv.reader.core.network.update

data class AppReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
)

data class AppRelease(
    val tagName: String,
    val name: String,
    val body: String,
    val htmlUrl: String,
    val assets: List<AppReleaseAsset> = emptyList(),
    val isPrerelease: Boolean = false,
)

/**
 * 版本号语义化比较：兼容 `v` 前缀与 `-alpha.N` / `-beta.N` / `-rc.N` 预发布后缀，
 * 与 CI 的 versionCode 顺序一致（同主版本下 `alpha < beta < rc < 正式版`，同频道按序号递增）。
 */
object AppUpdateVersion {

    private val suffixNumber = Regex("""\d+""")
    private val releasePattern = Regex(
        """v?(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)(?:-(?:alpha|beta|rc)\.[1-9][0-9]?)?""",
    )

    internal data class ParsedVersion(
        val segments: List<Int>,
        val channelRank: Int,
        val preNumber: Int,
    ) : Comparable<ParsedVersion> {
        val isPrerelease: Boolean get() = channelRank < 3

        override fun compareTo(other: ParsedVersion): Int {
            val n = maxOf(segments.size, other.segments.size)
            for (i in 0 until n) {
                val x = segments.getOrElse(i) { 0 }
                val y = other.segments.getOrElse(i) { 0 }
                if (x != y) return x.compareTo(y)
            }
            if (channelRank != other.channelRank) return channelRank.compareTo(other.channelRank)
            return preNumber.compareTo(other.preNumber)
        }
    }

    /** 远程解析失败或版本不高于本地时返回 false（宁可漏报不误报）。 */
    fun isNewer(local: String, remoteTag: String): Boolean {
        val remote = parse(remoteTag) ?: return false
        val installed = parse(local) ?: return false
        return remote > installed
    }

    internal fun latest(releases: Sequence<AppRelease>): AppRelease? {
        var best: AppRelease? = null
        var highest: ParsedVersion? = null
        for (release in releases) {
            val version = parse(release.tagName) ?: continue
            if (highest == null || version > highest) {
                highest = version
                best = release
            }
        }
        return best
    }

    fun isPrereleaseTag(tag: String): Boolean = parse(tag)?.isPrerelease == true

    // 归档只接受 CI 能发布的版本；主版本从 210 开始即使 alpha.1 也超过 Android 的 versionCode 上限。
    internal fun releaseVersion(name: String): ParsedVersion? {
        if (!releasePattern.matches(name)) return null
        return parse(name)?.takeIf { it.segments.first() < 210 }
    }

    private fun parse(version: String): ParsedVersion? {
        val cleaned = version.trim().removePrefix("v").removePrefix("V")
        val dashIdx = cleaned.indexOf('-')
        val base = if (dashIdx >= 0) cleaned.substring(0, dashIdx) else cleaned
        val segments = base.split('.')
        // 任一段含前导数字才算合法版本（过滤空串/纯文本）
        if (segments.none { seg -> seg.firstOrNull()?.isDigit() == true }) return null
        val parsedSegments = segments.map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        if (dashIdx < 0) {
            return ParsedVersion(parsedSegments, channelRank = 3, preNumber = 0)
        }
        val suffix = cleaned.substring(dashIdx + 1).lowercase()
        val channelRank = when {
            suffix.startsWith("alpha") -> 0
            suffix.startsWith("beta") -> 1
            suffix.startsWith("rc") -> 2
            else -> -1
        }
        val preNumber = suffixNumber.find(suffix)?.value?.toIntOrNull() ?: 0
        return ParsedVersion(parsedSegments, channelRank = channelRank, preNumber = preNumber)
    }
}

data class ReleaseNote(
    val tag: String,
    val notes: String?,
) : Comparable<ReleaseNote> {
    internal val version = requireNotNull(AppUpdateVersion.releaseVersion(tag))
    val isPrerelease: Boolean get() = version.isPrerelease
    override fun compareTo(other: ReleaseNote): Int = version.compareTo(other.version)
}

interface ReleaseArchive {
    val entries: List<ReleaseNote>
    val fallback: String
}

/** 起点不必在归档内。正式版汇总上个正式版以来的变化，即使途中预览版的版本号不同。 */
fun releaseNotesBetween(entries: List<ReleaseNote>, from: String, target: String): List<ReleaseNote> {
    val start = AppUpdateVersion.releaseVersion(from) ?: return emptyList()
    val end = AppUpdateVersion.releaseVersion(target) ?: return emptyList()
    if (start >= end) return emptyList()
    val range = entries.filter { it.version > start && it.version <= end }.sortedByDescending { it.version }
    if (range.firstOrNull()?.version != end) return emptyList()
    val lastStable = range.firstOrNull { !it.isPrerelease }?.version ?: start
    return range.filter { !it.isPrerelease || it.version > lastStable }
}
