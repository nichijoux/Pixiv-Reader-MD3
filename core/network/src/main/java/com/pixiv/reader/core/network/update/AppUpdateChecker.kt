package com.pixiv.reader.core.network.update

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pixiv.reader.core.common.config.UpdateChannel
import com.pixiv.reader.core.network.util.optLong
import com.pixiv.reader.core.network.util.optString
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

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
 * 按设备 [supportedAbis] 优先级匹配最合适的 Release APK：
 * 先按 ABI 顺序命中瘦身包（如 arm64-v8a），未命中则回退通用包（universal 或不含特定 ABI 标记的 APK）。
 */
fun selectApkAsset(
    assets: List<AppReleaseAsset>,
    supportedAbis: List<String>,
): AppReleaseAsset? {
    val apks = assets.filter {
        it.name.endsWith(".apk", ignoreCase = true) &&
            (it.downloadUrl.startsWith("https://", ignoreCase = true) ||
                it.downloadUrl.startsWith("http://", ignoreCase = true))
    }
    if (apks.isEmpty()) return null
    for (abi in supportedAbis) {
        val needle = abi.trim().lowercase()
        if (needle.isEmpty()) continue
        apks.firstOrNull { it.name.lowercase().contains(needle) }?.let { return it }
    }
    val knownAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86", "armeabi")
    return apks.firstOrNull { it.name.contains("universal", ignoreCase = true) }
        ?: apks.firstOrNull { asset ->
            val lower = asset.name.lowercase()
            knownAbis.none { lower.contains(it) }
        }
}

/**
 * 版本号语义化比较：兼容 `v` 前缀与 `-alpha.N` / `-beta.N` / `-rc.N` 预发布后缀，
 * 与 CI 的 versionCode 顺序一致（同主版本下 `alpha < beta < rc < 正式版`，同频道按序号递增）。
 */
object AppUpdateVersion {

    private data class ParsedVersion(
        val segments: List<Int>,
        val channelRank: Int,
        val preNumber: Int,
    ) : Comparable<ParsedVersion> {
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
        val cmp = compare(remoteTag, local) ?: return false
        return cmp > 0
    }

    internal fun compare(a: String, b: String): Int? {
        val va = parse(a) ?: return null
        val vb = parse(b) ?: return null
        return va.compareTo(vb)
    }

    internal fun parseSegments(version: String): List<Int>? = parse(version)?.segments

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
        val preNumber = Regex("""\d+""").find(suffix)?.value?.toIntOrNull() ?: 0
        return ParsedVersion(parsedSegments, channelRank = channelRank, preNumber = preNumber)
    }
}

/**
 * 读 GitHub Releases（CI 打 v* tag 自动发布）；匿名限额 60 次/小时/IP，
 * 故自动检查每进程仅一次，远低于限额。
 */
@Singleton
class AppUpdateChecker @Inject constructor() {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val releasesLatestUrl =
        "https://api.github.com/repos/nichijoux/Pixiv-Reader-MD3/releases/latest"

    private val releasesListUrl =
        "https://api.github.com/repos/nichijoux/Pixiv-Reader-MD3/releases?per_page=20"

    /**
     * 按 [channel] 查询最新可用版本：
     * - [UpdateChannel.STABLE]：仅查询正式版（`releases/latest`）；
     * - [UpdateChannel.PRERELEASE]：查询最近发布（`releases?per_page=20`），过滤草稿后按版本号取最高版本（含预发布与正式版）。
     * `null` = HTTP 404 或当前通道暂无可用发布（非错误）；其余失败走 [Result.failure]。
     */
    suspend fun latestRelease(
        channel: UpdateChannel = UpdateChannel.STABLE,
    ): Result<AppRelease?> = withContext(Dispatchers.IO) {
        runCatching {
            val url = when (channel) {
                UpdateChannel.STABLE -> releasesLatestUrl
                UpdateChannel.PRERELEASE -> releasesListUrl
            }
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                // GitHub API 要求 User-Agent，缺省返回 403
                .header("User-Agent", "PixivReader-Android")
                .build()
            client.newCall(request).execute().use { response ->
                // 404：仓库从未推送 v* tag / 未发布过 Release → 无更新而非故障
                if (response.code == 404) return@runCatching null
                check(response.isSuccessful) { "GitHub API HTTP ${response.code}" }
                val body = response.body?.string().orEmpty()
                when (channel) {
                    UpdateChannel.STABLE -> parseRelease(body) ?: error("Release 响应缺少必要字段")
                    UpdateChannel.PRERELEASE -> parseLatestFromList(body, includePrerelease = true)
                }
            }
        }
    }

    internal fun parseRelease(json: String): AppRelease? {
        if (json.isBlank()) return null
        val obj = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return null
        return parseReleaseObject(obj)
    }

    /** 解析 releases 列表并按语义版本号选出最新版本，过滤 draft；不合法元素自动跳过。 */
    internal fun parseLatestFromList(json: String, includePrerelease: Boolean): AppRelease? {
        if (json.isBlank()) return null
        val arr = runCatching { JsonParser.parseString(json).asJsonArray }.getOrNull() ?: return null
        var best: AppRelease? = null
        for (elem in arr) {
            val obj = elem.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            if (obj.optBoolean("draft")) continue
            val release = parseReleaseObject(obj) ?: continue
            if (!includePrerelease && release.isPrerelease) continue
            val currentBest = best
            if (currentBest == null) {
                best = release
            } else {
                val cmp = AppUpdateVersion.compare(release.tagName, currentBest.tagName)
                if (cmp != null && cmp > 0) {
                    best = release
                }
            }
        }
        return best
    }

    private fun parseReleaseObject(obj: JsonObject): AppRelease? {
        val tag = obj.optString("tag_name")
        if (tag.isBlank()) return null
        val assets = obj.get("assets")
            ?.takeIf { it.isJsonArray }
            ?.asJsonArray
            ?.mapNotNull { elem ->
                val item = elem.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                val name = item.optString("name").trim()
                val downloadUrl = item.optString("browser_download_url").trim()
                if (name.isEmpty() || downloadUrl.isEmpty()) return@mapNotNull null
                AppReleaseAsset(name = name, downloadUrl = downloadUrl, sizeBytes = item.optLong("size", 0L))
            }
            .orEmpty()
        return AppRelease(
            tagName = tag,
            name = obj.optString("name"),
            body = obj.optString("body"),
            htmlUrl = obj.optString("html_url", "https://github.com/nichijoux/Pixiv-Reader-MD3/releases"),
            assets = assets,
            isPrerelease = obj.optBoolean("prerelease"),
        )
    }
}

private fun JsonObject.optBoolean(key: String, default: Boolean = false): Boolean {
    val elem = get(key) ?: return default
    if (elem.isJsonNull || !elem.isJsonPrimitive) return default
    return runCatching { elem.asBoolean }.getOrDefault(default)
}
