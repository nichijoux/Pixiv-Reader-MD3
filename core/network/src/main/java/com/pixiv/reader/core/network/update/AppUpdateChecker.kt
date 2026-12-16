package com.pixiv.reader.core.network.update

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pixiv.reader.core.common.config.UpdateChannel
import com.pixiv.reader.core.network.download.executeCancellable
import com.pixiv.reader.core.network.util.optLong
import com.pixiv.reader.core.network.util.optString
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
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
    val abiPattern = Regex("(?<![a-z0-9])(arm64-v8a|armeabi-v7a|x86_64|x86|armeabi)(?![a-z0-9])")
    for (abi in supportedAbis) {
        val needle = abi.trim().lowercase()
        if (needle.isEmpty()) continue
        apks.firstOrNull { asset -> abiPattern.findAll(asset.name.lowercase()).any { it.value == needle } }?.let { return it }
    }
    return apks.firstOrNull { it.name.contains("universal", ignoreCase = true) }
        ?: apks.firstOrNull { asset ->
            val lower = asset.name.lowercase()
            !abiPattern.containsMatchIn(lower)
        }
}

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
        val cmp = compare(remoteTag, local) ?: return false
        return cmp > 0
    }

    internal fun isValidTag(tag: String) = parse(tag) != null

    internal fun compare(a: String, b: String): Int? {
        val va = parse(a) ?: return null
        val vb = parse(b) ?: return null
        return va.compareTo(vb)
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

/**
 * GitHub API 触发速率限制（403/429）且网页端降级同样不可达时抛出，
 * 携带可选的配额重置时间（Unix 秒），供 UI 展示可读提示。
 */
class UpdateRateLimitedException(
    val resetEpochSeconds: Long? = null,
) : IllegalStateException("GitHub API rate limit exceeded")

/**
 * 读 GitHub Releases（CI 打 v* tag 自动发布）：
 * - 默认走 GitHub REST API 并附带 ETag / `If-None-Match` 条件缓存（304 不消耗配额）；
 * - 遇到 403/429（共享代理出口常见限流）自动降级到不计入 REST API 配额的 GitHub 网页端点
 *   （`releases/latest` 302、`releases.atom`、`releases/expanded_assets/<tag>`）。
 */
@Singleton
class AppUpdateChecker internal constructor(
    private val client: OkHttpClient,
    private val apiBaseUrl: String,
    private val webBaseUrl: String,
) {

    @Inject
    constructor() : this(
        client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build(),
        apiBaseUrl = DEFAULT_API_BASE_URL,
        webBaseUrl = DEFAULT_WEB_BASE_URL,
    )

    private val noRedirectClient: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private data class CachedApiResponse(
        val etag: String,
        val release: AppRelease?,
    )

    private data class AtomReleaseEntry(
        val tagName: String,
        val title: String,
        val body: String,
        val htmlUrl: String,
    )

    private val apiCache = ConcurrentHashMap<UpdateChannel, CachedApiResponse>()

    @Volatile
    private var lastHistory: Pair<AppReleaseAsset, List<ReleaseNote>>? = null

    private val releasesLatestApiUrl: String
        get() = "${apiBaseUrl.trimEnd('/')}/repos/$REPO_PATH/releases/latest"

    private val releasesListApiUrl: String
        get() = "${apiBaseUrl.trimEnd('/')}/repos/$REPO_PATH/releases?per_page=20"

    private val releasesLatestWebUrl: String
        get() = "${webBaseUrl.trimEnd('/')}/$REPO_PATH/releases/latest"

    private val releasesAtomUrl: String
        get() = "${webBaseUrl.trimEnd('/')}/$REPO_PATH/releases.atom"

    private fun expandedAssetsUrl(tagName: String): String =
        "${webBaseUrl.trimEnd('/')}/$REPO_PATH/releases/expanded_assets/${encodePathSegment(tagName)}"

    private fun releaseTagWebUrl(tagName: String): String =
        "${webBaseUrl.trimEnd('/')}/$REPO_PATH/releases/tag/${encodePathSegment(tagName)}"

    /** 仅弹窗展示时调用；附件异常或缺少目标版时返回 null，不阻塞检查更新与 APK 下载。 */
    suspend fun fetchHistory(release: AppRelease, currentVersion: String): List<ReleaseNote>? =
        withContext(Dispatchers.IO) {
            val from = AppUpdateVersion.releaseVersion(currentVersion) ?: return@withContext null
            val tag = release.tagName
            val target = AppUpdateVersion.releaseVersion(tag) ?: return@withContext null
            if (!tag.startsWith('v') || from >= target) return@withContext null
            val url = "${webBaseUrl.trimEnd('/')}/$REPO_PATH/releases/download/$tag/history.json"
            val asset = release.assets.singleOrNull {
                it.name == "history.json" && it.downloadUrl == url && it.sizeBytes in 0L..ReleaseHistory.MAX_BYTES.toLong()
            } ?: return@withContext null
            val cached = lastHistory?.takeIf { it.first == asset }?.second
            val entries = cached ?: try {
                withTimeoutOrNull(6_000L) { downloadHistory(asset) } ?: return@withContext null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@withContext null
            }
            val range = ReleaseHistory.between(entries, currentVersion, tag)
            if (range.firstOrNull()?.notes == null) return@withContext null
            lastHistory = asset to entries
            range
        }

    private suspend fun downloadHistory(asset: AppReleaseAsset): List<ReleaseNote>? {
        var request = Request.Builder()
            .url(asset.downloadUrl)
            .header("User-Agent", USER_AGENT)
            .build()
        // GitHub 将 Release 附件重定向到带临时签名的 CDN，只跟随一次且不接受任意外部地址。
        repeat(2) {
            val result = noRedirectClient.newCall(request).executeCancellable { response ->
                if (response.isRedirect) {
                    val cdn = response.header("Location")?.toHttpUrlOrNull()
                    check(cdn != null && cdn.isHttps && cdn.port == 443 &&
                        (cdn.host == "release-assets.githubusercontent.com" || cdn.host == "objects.githubusercontent.com"))
                    request = request.newBuilder().url(cdn).build()
                    return@executeCancellable null
                }
                check(response.code == 200 && response.body.contentLength() <= ReleaseHistory.MAX_BYTES)
                val source = response.body.source()
                check(!source.request(ReleaseHistory.MAX_BYTES + 1L))
                check(asset.sizeBytes == 0L || source.buffer.size == asset.sizeBytes)
                ReleaseHistory.parse(source.readByteArray().decodeToString(throwOnInvalidSequence = true))
            }
            if (result != null) return result
        }
        return null
    }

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
                UpdateChannel.STABLE -> releasesLatestApiUrl
                UpdateChannel.PRERELEASE -> releasesListApiUrl
            }
            val cached = apiCache[channel]
            val requestBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                // GitHub API 要求 User-Agent，缺省返回 403
                .header("User-Agent", USER_AGENT)
            if (cached != null) {
                requestBuilder.header("If-None-Match", cached.etag)
            }
            client.newCall(requestBuilder.build()).execute().use { response ->
                when (response.code) {
                    // 304：远端未变化，直接复用缓存且不扣减 GitHub API 配额
                    304 -> if (cached != null) {
                        return@runCatching cached.release
                    } else {
                        return@runCatching fetchViaWebFallback(channel)
                    }
                    // 404：仓库从未推送 v* tag / 未发布过 Release → 无更新而非故障
                    404 -> return@runCatching null
                    // 403/429：常见于共享代理出口触发匿名 60 次/小时限流，自动降级至网页端
                    403, 429 -> {
                        val bodyPreview = response.body.string()
                        val remaining = response.header("X-RateLimit-Remaining")
                        val resetEpoch = response.header("X-RateLimit-Reset")?.trim()?.toLongOrNull()
                        val isRateLimited = response.code == 429 ||
                            remaining == "0" ||
                            bodyPreview.contains("rate limit", ignoreCase = true)
                        return@runCatching runCatching { fetchViaWebFallback(channel) }
                            .getOrElse {
                                if (isRateLimited) {
                                    throw UpdateRateLimitedException(resetEpoch)
                                }
                                error("GitHub API HTTP ${response.code}")
                            }
                    }
                }
                check(response.isSuccessful) { "GitHub API HTTP ${response.code}" }
                val body = response.body.string()
                val parsed = when (channel) {
                    UpdateChannel.STABLE -> parseRelease(body) ?: error("Release 响应缺少必要字段")
                    UpdateChannel.PRERELEASE -> parseLatestFromList(body, includePrerelease = true)
                }
                val etag = response.header("ETag")?.trim()
                if (!etag.isNullOrEmpty()) {
                    apiCache[channel] = CachedApiResponse(etag = etag, release = parsed)
                }
                parsed
            }
        }
    }

    /**
     * 网页端降级通道（不计入 GitHub REST API 60 次/小时配额）：
     * - 正式版：`releases/latest` 302 拿最新 tag + `expanded_assets/<tag>` 拿 APK + `releases.atom` 补全更新说明；
     * - 预发布版：`releases.atom` 按语义版本号挑出最高版本 + `expanded_assets/<tag>` 拿 APK。
     */
    private fun fetchViaWebFallback(channel: UpdateChannel): AppRelease? = when (channel) {
        UpdateChannel.STABLE -> fetchStableViaWeb()
        UpdateChannel.PRERELEASE -> fetchPrereleaseViaWeb()
    }

    private fun fetchStableViaWeb(): AppRelease? {
        val tag = fetchLatestStableTagFromRedirect() ?: return null
        val atomMatch = runCatching { fetchReleasesAtomEntries() }
            .getOrNull()
            ?.firstOrNull { it.tagName.equals(tag, ignoreCase = true) }
        val assets = runCatching { fetchExpandedAssets(tag) }.getOrDefault(emptyList())
        return AppRelease(
            tagName = tag,
            name = atomMatch?.title?.takeIf { it.isNotBlank() } ?: tag,
            body = atomMatch?.body.orEmpty(),
            htmlUrl = atomMatch?.htmlUrl?.takeIf { it.isNotBlank() } ?: releaseTagWebUrl(tag),
            assets = assets,
            isPrerelease = false,
        )
    }

    private fun fetchPrereleaseViaWeb(): AppRelease? {
        val entries = fetchReleasesAtomEntries() ?: return null
        val best = pickHighestAtomEntry(entries) ?: return null
        val assets = runCatching { fetchExpandedAssets(best.tagName) }.getOrDefault(emptyList())
        return AppRelease(
            tagName = best.tagName,
            name = best.title.ifBlank { best.tagName },
            body = best.body,
            htmlUrl = best.htmlUrl.ifBlank { releaseTagWebUrl(best.tagName) },
            assets = assets,
            isPrerelease = AppUpdateVersion.isPrereleaseTag(best.tagName),
        )
    }

    private fun fetchLatestStableTagFromRedirect(): String? {
        val request = Request.Builder()
            .url(releasesLatestWebUrl)
            .header("Accept", "text/html,application/xhtml+xml")
            .header("User-Agent", USER_AGENT)
            .build()
        noRedirectClient.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (response.code in 300..399) {
                val location = response.header("Location").orEmpty()
                return parseTagFromRedirectLocation(location)
            }
            check(response.isSuccessful) { "GitHub Web HTTP ${response.code}" }
            // 部分代理可能透明跟随重定向，兜底从最终 URL 或正文链接提取
            parseTagFromRedirectLocation(response.request.url.toString())?.let { return it }
            val html = response.body.string()
            return parseTagFromRedirectLocation(html)
        }
    }

    private fun fetchReleasesAtomEntries(): List<AtomReleaseEntry>? {
        val request = Request.Builder()
            .url(releasesAtomUrl)
            .header("Accept", "application/atom+xml,application/xml,text/xml")
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            check(response.isSuccessful) { "GitHub Atom HTTP ${response.code}" }
            return parseReleasesAtomEntries(response.body.string(), webBaseUrl)
        }
    }

    private fun fetchExpandedAssets(tagName: String): List<AppReleaseAsset> {
        val request = Request.Builder()
            .url(expandedAssetsUrl(tagName))
            .header("Accept", "text/html")
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            return parseExpandedAssetsHtml(response.body.string(), webBaseUrl)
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
            if (!AppUpdateVersion.isValidTag(release.tagName)) continue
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

    /** 从 `releases/latest` 的重定向 `Location` 提取 tag 名称（无正式发布指向 `/releases` 时返回 null）。 */
    internal fun parseTagFromRedirectLocation(location: String): String? {
        val match = TAG_IN_URL_REGEX.find(location) ?: return null
        val raw = match.groupValues[1].trim()
        if (raw.isEmpty()) return null
        return decodeUrlComponent(raw)
    }

    /**
     * 解析 GitHub `releases/expanded_assets/<tag>` HTML 片段，提取所有 `/releases/download/...` 附件链接。
     * `sizeBytes` 留 0：页面仅展示四舍五入后的近似大小，不可用于下载器的精确字节校验与缓存复用比对。
     */
    internal fun parseExpandedAssetsHtml(
        html: String,
        baseUrl: String = DEFAULT_WEB_BASE_URL,
    ): List<AppReleaseAsset> {
        if (html.isBlank()) return emptyList()
        val host = baseUrl.trimEnd('/')
        val seen = LinkedHashSet<String>()
        val result = ArrayList<AppReleaseAsset>()
        for (match in ASSET_HREF_REGEX.findAll(html)) {
            val rawHref = unescapeEntities(match.groupValues[1].trim())
            if (rawHref.isEmpty()) continue
            val fullUrl = when {
                rawHref.startsWith("https://", ignoreCase = true) ||
                    rawHref.startsWith("http://", ignoreCase = true) -> rawHref
                rawHref.startsWith("/") -> "$host$rawHref"
                else -> "$host/$rawHref"
            }
            if (!seen.add(fullUrl)) continue
            val pathOnly = fullUrl.substringBefore('?').substringBefore('#')
            val rawName = pathOnly.substringAfterLast('/')
            val decodedName = decodeUrlComponent(rawName).trim()
            if (decodedName.isEmpty()) continue
            result.add(AppReleaseAsset(name = decodedName, downloadUrl = fullUrl, sizeBytes = 0L))
        }
        return result
    }

    /** 解析 GitHub `releases.atom` XML，提取各版本 tag、标题、HTML 转 Markdown 的更新日志与页面链接。 */
    internal fun parseReleasesAtom(
        xml: String,
        baseUrl: String = DEFAULT_WEB_BASE_URL,
    ): List<AppRelease> {
        val entries = parseReleasesAtomEntries(xml, baseUrl)
        return entries.map { entry ->
            AppRelease(
                tagName = entry.tagName,
                name = entry.title.ifBlank { entry.tagName },
                body = entry.body,
                htmlUrl = entry.htmlUrl,
                assets = emptyList(),
                isPrerelease = AppUpdateVersion.isPrereleaseTag(entry.tagName),
            )
        }
    }

    private fun parseReleasesAtomEntries(
        xml: String,
        baseUrl: String = DEFAULT_WEB_BASE_URL,
    ): List<AtomReleaseEntry> {
        if (xml.isBlank()) return emptyList()
        val host = baseUrl.trimEnd('/')
        val result = ArrayList<AtomReleaseEntry>()
        for (match in ATOM_ENTRY_REGEX.findAll(xml)) {
            val block = match.groupValues[1]
            val rawHref = ATOM_LINK_HREF_REGEX.find(block)?.groupValues?.get(1)?.let(::unescapeEntities).orEmpty()
            val htmlUrl = when {
                rawHref.startsWith("https://", ignoreCase = true) ||
                    rawHref.startsWith("http://", ignoreCase = true) -> rawHref
                rawHref.startsWith("/") -> "$host$rawHref"
                else -> ""
            }
            val idText = ATOM_ID_REGEX.find(block)?.groupValues?.get(1)?.trim().orEmpty()
            val tagName = parseTagFromRedirectLocation(htmlUrl)
                ?: idText.substringAfterLast('/', "").takeIf { it.isNotBlank() }?.let(::decodeUrlComponent)
                ?: continue
            val title = ATOM_TITLE_REGEX.find(block)?.groupValues?.get(1)
                ?.let(::unescapeEntities)
                ?.trim()
                .orEmpty()
            val rawContent = ATOM_CONTENT_REGEX.find(block)?.groupValues?.get(1).orEmpty()
            val decodedHtml = unescapeEntities(rawContent)
            val body = htmlToMarkdown(decodedHtml)
            result.add(
                AtomReleaseEntry(
                    tagName = tagName,
                    title = title,
                    body = body,
                    htmlUrl = htmlUrl.ifBlank { "$host/$REPO_PATH/releases/tag/${encodePathSegment(tagName)}" },
                ),
            )
        }
        return result
    }

    private fun pickHighestAtomEntry(entries: List<AtomReleaseEntry>): AtomReleaseEntry? {
        var best: AtomReleaseEntry? = null
        for (entry in entries) {
            if (!AppUpdateVersion.isValidTag(entry.tagName)) continue
            val currentBest = best
            if (currentBest == null) {
                best = entry
            } else {
                val cmp = AppUpdateVersion.compare(entry.tagName, currentBest.tagName)
                if (cmp != null && cmp > 0) {
                    best = entry
                }
            }
        }
        return best
    }

    /** 将 GitHub Atom `<content type="html">` 渲染片段还原为 `ChangelogMarkdownText` 兼容的轻量 Markdown。 */
    internal fun htmlToMarkdown(html: String): String {
        if (html.isBlank()) return ""
        var text = html.replace("\r\n", "\n").replace("\r", "\n")
        // 标题 <h1>..<h6> -> #..######
        text = HTML_HEADING_REGEX.replace(text) { m ->
            val level = m.groupValues[1].toIntOrNull()?.coerceIn(1, 6) ?: 3
            val inner = stripRemainingTags(m.groupValues[2]).trim()
            if (inner.isEmpty()) "" else "\n\n${"#".repeat(level)} $inner\n"
        }
        // 行内链接 <a href="...">label</a> -> [label](url)
        text = HTML_ANCHOR_REGEX.replace(text) { m ->
            val href = unescapeEntities(m.groupValues[1].trim())
            val label = stripRemainingTags(m.groupValues[2]).trim()
            when {
                href.isEmpty() -> label
                label.isEmpty() || label == href -> href
                else -> "[$label]($href)"
            }
        }
        // 粗体 / 斜体 / 行内代码
        text = HTML_STRONG_REGEX.replace(text) { m ->
            val inner = m.groupValues[1].trim()
            if (inner.isEmpty()) "" else "**$inner**"
        }
        text = HTML_EM_REGEX.replace(text) { m ->
            val inner = m.groupValues[1].trim()
            if (inner.isEmpty()) "" else "*$inner*"
        }
        text = HTML_CODE_REGEX.replace(text) { m ->
            val inner = m.groupValues[1].trim()
            if (inner.isEmpty()) "" else "`$inner`"
        }
        // 列表项与段落换行
        text = HTML_LI_OPEN_REGEX.replace(text, "\n- ")
        text = HTML_LI_CLOSE_REGEX.replace(text, "")
        text = HTML_BR_REGEX.replace(text, "\n")
        text = HTML_BLOCK_BREAK_REGEX.replace(text, "\n")
        text = HTML_HR_REGEX.replace(text, "\n---\n")
        text = stripRemainingTags(text)
        text = unescapeEntities(text)
        return text
            .lines()
            .map { it.trimEnd() }
            .joinToString("\n")
            .replace(MULTI_BLANK_LINE_REGEX, "\n\n")
            .trim()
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
            htmlUrl = obj.optString("html_url", "${webBaseUrl.trimEnd('/')}/$REPO_PATH/releases"),
            assets = assets,
            isPrerelease = obj.optBoolean("prerelease"),
        )
    }

    companion object {
        private const val REPO_PATH = "nichijoux/Pixiv-Reader-MD3"
        private const val DEFAULT_API_BASE_URL = "https://api.github.com"
        private const val DEFAULT_WEB_BASE_URL = "https://github.com"
        private const val USER_AGENT = "PixivReader-Android"

        private val TAG_IN_URL_REGEX = Regex("""/releases/tag/([^/?#"'\s<>]+)""")
        private val ASSET_HREF_REGEX = Regex(
            """href\s*=\s*["']([^"']*/releases/download/[^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
        private val ATOM_ENTRY_REGEX = Regex(
            """<entry\b[^>]*>(.*?)</entry>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        private val ATOM_LINK_HREF_REGEX = Regex(
            """<link\b[^>]*href\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
        private val ATOM_ID_REGEX = Regex(
            """<id\b[^>]*>(.*?)</id>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        private val ATOM_TITLE_REGEX = Regex(
            """<title\b[^>]*>(.*?)</title>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        private val ATOM_CONTENT_REGEX = Regex(
            """<content\b[^>]*>(.*?)</content>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )

        private val HTML_HEADING_REGEX = Regex(
            """<h([1-6])\b[^>]*>(.*?)</h\1>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        private val HTML_ANCHOR_REGEX = Regex(
            """<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        private val HTML_STRONG_REGEX = Regex(
            """<(?:strong|b)\b[^>]*>(.*?)</(?:strong|b)>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        private val HTML_EM_REGEX = Regex(
            """<(?:em|i)\b[^>]*>(.*?)</(?:em|i)>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        private val HTML_CODE_REGEX = Regex(
            """<code\b[^>]*>(.*?)</code>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        private val HTML_LI_OPEN_REGEX = Regex("""\s*<li\b[^>]*>\s*""", RegexOption.IGNORE_CASE)
        private val HTML_LI_CLOSE_REGEX = Regex("""\s*</li>""", RegexOption.IGNORE_CASE)
        private val HTML_BR_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
        private val HTML_HR_REGEX = Regex("""<hr\s*/?>""", RegexOption.IGNORE_CASE)
        private val HTML_BLOCK_BREAK_REGEX = Regex(
            """</?(?:p|ul|ol|div|blockquote|pre)\b[^>]*>""",
            RegexOption.IGNORE_CASE,
        )
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val NUMERIC_ENTITY_REGEX = Regex("""&#(x?[0-9a-fA-F]+);""")
        private val MULTI_BLANK_LINE_REGEX = Regex("""\n{3,}""")

        private fun stripRemainingTags(text: String): String = HTML_TAG_REGEX.replace(text, "")

        private fun encodePathSegment(segment: String): String =
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

        private fun decodeUrlComponent(raw: String): String =
            runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)

        private fun unescapeEntities(raw: String): String {
            if (!raw.contains('&')) return raw
            val named = raw
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&nbsp;", " ")
            val numeric = NUMERIC_ENTITY_REGEX.replace(named) { m ->
                val token = m.groupValues[1]
                val codePoint = if (token.startsWith("x", ignoreCase = true)) {
                    token.substring(1).toIntOrNull(16)
                } else {
                    token.toIntOrNull(10)
                }
                if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                    String(Character.toChars(codePoint))
                } else {
                    m.value
                }
            }
            // `&amp;` 最后反转义，避免把 `&amp;lt;` 误二次解码成 `<`
            return numeric.replace("&amp;", "&")
        }
    }
}

private fun JsonObject.optBoolean(key: String, default: Boolean = false): Boolean {
    val elem = get(key) ?: return default
    if (elem.isJsonNull || !elem.isJsonPrimitive) return default
    return runCatching { elem.asBoolean }.getOrDefault(default)
}
