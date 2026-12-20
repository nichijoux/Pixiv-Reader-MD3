package com.pixiv.reader.core.network.update

import com.pixiv.reader.core.common.config.UpdateChannel
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {
    @Test
    fun abiTokensDoNotMatchLongerVariants() {
        val assets = listOf("app-x86_64.apk", "app-armeabi-v7a.apk").map {
            AppReleaseAsset(it, "https://example.com/$it", 1L)
        }
        assertNull(selectApkAsset(assets, listOf("x86", "armeabi")))
    }

    // ── AppUpdateVersion.isNewer：语义化比较 ──

    @Test
    fun `remote patch newer`() {
        assertTrue(AppUpdateVersion.isNewer("1.2.3", "v1.2.4"))
    }

    @Test
    fun `remote minor and major newer`() {
        assertTrue(AppUpdateVersion.isNewer("1.2.3", "v1.3.0"))
        assertTrue(AppUpdateVersion.isNewer("1.2.3", "v2.0.0"))
    }

    @Test
    fun `same or older version not newer`() {
        assertFalse(AppUpdateVersion.isNewer("1.2.3", "v1.2.3"))
        assertFalse(AppUpdateVersion.isNewer("0.1.0", "v0.1.0"))
        assertFalse(AppUpdateVersion.isNewer("1.2.3", "v1.2.2"))
    }

    @Test
    fun `missing segments treated as zero`() {
        // 远程 v1.2.1 > 本地 1.2（=1.2.0）；远程 v1.2 < 本地 1.2.3
        assertTrue(AppUpdateVersion.isNewer("1.2", "v1.2.1"))
        assertFalse(AppUpdateVersion.isNewer("1.2.3", "v1.2"))
    }

    @Test
    fun `suffix segment uses leading digits`() {
        assertTrue(AppUpdateVersion.isNewer("1.2.3", "1.2.4-beta"))
        assertFalse(AppUpdateVersion.isNewer("1.2.3", "1.2.3-rc.1"))
    }

    @Test
    fun `prerelease ordering follows alpha beta rc stable`() {
        assertTrue(AppUpdateVersion.isNewer("0.7.0", "v0.7.1-beta.1"))
        assertTrue(AppUpdateVersion.isNewer("0.7.1-alpha.1", "v0.7.1-alpha.2"))
        assertTrue(AppUpdateVersion.isNewer("0.7.1-alpha.2", "v0.7.1-beta.1"))
        assertTrue(AppUpdateVersion.isNewer("0.7.1-beta.1", "v0.7.1-beta.2"))
        assertTrue(AppUpdateVersion.isNewer("0.7.1-beta.2", "v0.7.1-rc.1"))
        assertTrue(AppUpdateVersion.isNewer("0.7.1-rc.1", "v0.7.1"))
        assertFalse(AppUpdateVersion.isNewer("0.7.1-beta.2", "v0.7.1-beta.1"))
        assertFalse(AppUpdateVersion.isNewer("0.7.1-beta.1", "v0.7.1-beta.1"))
        assertFalse(AppUpdateVersion.isNewer("0.7.1", "v0.7.1-beta.2"))
    }

    @Test
    fun `invalid versions never newer`() {
        // 本地空串 / 远程缺失 / 纯文本 tag：宁可漏报不误报
        assertFalse(AppUpdateVersion.isNewer("", "v1.2.3"))
        assertFalse(AppUpdateVersion.isNewer("1.2.3", ""))
        assertFalse(AppUpdateVersion.isNewer("1.2.3", "latest"))
    }

    // ── parseRelease：GitHub 响应解析 ──

    private val checker = AppUpdateChecker()

    @Test
    fun `parse release extracts required fields`() {
        val json = """
            {"tag_name":"v1.2.3","name":"PixivReader v1.2.3","body":"## 更新\n- 修复若干问题",
             "html_url":"https://github.com/nichijoux/Pixiv-Reader-MD3/releases/tag/v1.2.3"}
        """.trimIndent()
        val release = checker.parseRelease(json)
        assertEquals("v1.2.3", release?.tagName)
        assertEquals("PixivReader v1.2.3", release?.name)
        assertEquals("## 更新\n- 修复若干问题", release?.body)
        assertEquals(
            "https://github.com/nichijoux/Pixiv-Reader-MD3/releases/tag/v1.2.3",
            release?.htmlUrl,
        )
    }

    @Test
    fun `parse release tolerates null optional fields`() {
        val json = """{"tag_name":"v0.1.0","name":null,"body":null,"html_url":null}"""
        val release = checker.parseRelease(json)
        assertEquals("v0.1.0", release?.tagName)
        assertEquals("", release?.name)
        assertEquals("", release?.body)
        // html_url 缺省回退到 Releases 列表页
        assertTrue(release?.htmlUrl?.startsWith("https://github.com/nichijoux/Pixiv-Reader-MD3/releases") == true)
    }

    @Test
    fun `parse release invalid input returns null`() {
        assertNull(checker.parseRelease("""{"name":"no tag"}"""))
        assertNull(checker.parseRelease(""))
        assertNull(checker.parseRelease("not json at all"))
    }

    // ── Release assets 解析与 ABI 匹配 ──

    @Test
    fun `parse release extracts apk assets`() {
        val json = """
            {
              "tag_name": "v0.7.0",
              "name": "v0.7.0",
              "body": "## 更新",
              "html_url": "https://github.com/nichijoux/Pixiv-Reader-MD3/releases/tag/v0.7.0",
              "assets": [
                {"name": "PixivReader-0.7.0-arm64-v8a.apk", "browser_download_url": "https://github.com/r/arm64.apk", "size": 18000000},
                {"name": "PixivReader-0.7.0-armeabi-v7a.apk", "browser_download_url": "https://github.com/r/v7a.apk", "size": 16000000},
                {"name": "checksums.txt", "browser_download_url": "https://github.com/r/checksums.txt", "size": 512}
              ]
            }
        """.trimIndent()
        val release = checker.parseRelease(json)!!
        assertEquals(3, release.assets.size)
        val picked = selectApkAsset(release.assets, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("PixivReader-0.7.0-arm64-v8a.apk", picked?.name)
        assertEquals("https://github.com/r/arm64.apk", picked?.downloadUrl)
        assertEquals(18000000L, picked?.sizeBytes)
    }

    @Test
    fun `selectApkAsset follows device abi order and falls back to universal`() {
        val arm64 = AppReleaseAsset("PixivReader-0.7.0-arm64-v8a.apk", "https://example.com/arm64.apk", 10L)
        val v7a = AppReleaseAsset("PixivReader-0.7.0-armeabi-v7a.apk", "https://example.com/v7a.apk", 9L)
        val universal = AppReleaseAsset("PixivReader-0.7.0-universal.apk", "https://example.com/uni.apk", 20L)
        val nonApk = AppReleaseAsset("notes.txt", "https://example.com/notes.txt", 1L)

        assertEquals(v7a, selectApkAsset(listOf(arm64, v7a, nonApk), listOf("armeabi-v7a")))
        assertEquals(universal, selectApkAsset(listOf(arm64, v7a, universal), listOf("x86_64")))
        assertNull(selectApkAsset(listOf(arm64, v7a, nonApk), listOf("x86_64")))
    }

    @Test
    fun `sanitizeApkFileName strips unsafe path segments`() {
        assertEquals(
            "PixivReader-0.7.0-arm64-v8a.apk",
            AppUpdateDownloader.sanitizeApkFileName("../evil/PixivReader-0.7.0-arm64-v8a.apk", "v0.7.0"),
        )
        assertEquals(
            "app_release.apk",
            AppUpdateDownloader.sanitizeApkFileName("app release", "v0.7.0"),
        )
    }

    @Test
    fun `parseLatestFromList picks highest version and respects channel and draft`() {
        val json = """
            [
              {"tag_name":"nightly","html_url":"https://example.com/nightly"},
              {"tag_name":"v0.8.0-alpha.1","name":"draft","body":"","html_url":"","draft":true,"prerelease":true},
              {"tag_name":"v0.7.1-beta.1","name":"beta1","body":"beta","html_url":"https://example.com/b1","draft":false,"prerelease":true},
              {"tag_name":"v0.7.0","name":"stable","body":"stable","html_url":"https://example.com/s","draft":false,"prerelease":false},
              {"tag_name":"v0.7.1-beta.2","name":"beta2","body":"beta2","html_url":"https://example.com/b2","draft":false,"prerelease":true}
            ]
        """.trimIndent()
        val pre = checker.parseLatestFromList(json, includePrerelease = true)
        assertEquals("v0.7.1-beta.2", pre?.tagName)
        assertTrue(pre?.isPrerelease == true)

        val stable = checker.parseLatestFromList(json, includePrerelease = false)
        assertEquals("v0.7.0", stable?.tagName)
        assertFalse(stable?.isPrerelease == true)
    }

    @Test
    fun `parseLatestFromList prefers stable over prerelease of same version`() {
        val json = """
            [
              {"tag_name":"v0.7.1-beta.2","name":"beta2","body":"","html_url":"","draft":false,"prerelease":true},
              {"tag_name":"v0.7.1","name":"stable","body":"","html_url":"","draft":false,"prerelease":false}
            ]
        """.trimIndent()
        val picked = checker.parseLatestFromList(json, includePrerelease = true)
        assertEquals("v0.7.1", picked?.tagName)
        assertFalse(picked?.isPrerelease == true)
    }

    // ── 网页端降级解析（重定向 / expanded_assets / Atom / HTML→Markdown） ──

    @Test
    fun `isPrereleaseTag detects prerelease suffix`() {
        assertTrue(AppUpdateVersion.isPrereleaseTag("v0.7.1-alpha.1"))
        assertTrue(AppUpdateVersion.isPrereleaseTag("v0.7.1-beta.4"))
        assertTrue(AppUpdateVersion.isPrereleaseTag("v0.7.1-rc.1"))
        assertFalse(AppUpdateVersion.isPrereleaseTag("v0.7.1"))
        assertFalse(AppUpdateVersion.isPrereleaseTag("invalid"))
    }

    @Test
    fun `parseTagFromRedirectLocation extracts decoded tag or returns null`() {
        assertEquals(
            "v0.7.0",
            checker.parseTagFromRedirectLocation("https://github.com/nichijoux/Pixiv-Reader-MD3/releases/tag/v0.7.0"),
        )
        assertEquals(
            "v0.7.1-beta.4",
            checker.parseTagFromRedirectLocation("/nichijoux/Pixiv-Reader-MD3/releases/tag/v0.7.1-beta.4?foo=1"),
        )
        assertNull(checker.parseTagFromRedirectLocation("https://github.com/nichijoux/Pixiv-Reader-MD3/releases"))
    }

    @Test
    fun `parseExpandedAssetsHtml extracts apk links and skips source archives`() {
        val html = """
            <ul>
              <li>
                <a href="/nichijoux/Pixiv-Reader-MD3/releases/download/v0.7.1-beta.4/PixivReader-0.7.1-beta.4-arm64-v8a.apk" rel="nofollow">
                  <span>PixivReader-0.7.1-beta.4-arm64-v8a.apk</span>
                </a>
                <span>10.7 MB</span>
              </li>
              <li>
                <a href="/nichijoux/Pixiv-Reader-MD3/releases/download/v0.7.1-beta.4/PixivReader-0.7.1-beta.4-armeabi-v7a.apk">
                  <span>PixivReader-0.7.1-beta.4-armeabi-v7a.apk</span>
                </a>
              </li>
              <li>
                <a href="/nichijoux/Pixiv-Reader-MD3/archive/refs/tags/v0.7.1-beta.4.zip">Source code (zip)</a>
              </li>
            </ul>
        """.trimIndent()
        val assets = checker.parseExpandedAssetsHtml(html)
        assertEquals(2, assets.size)
        assertEquals("PixivReader-0.7.1-beta.4-arm64-v8a.apk", assets[0].name)
        assertEquals(
            "https://github.com/nichijoux/Pixiv-Reader-MD3/releases/download/v0.7.1-beta.4/PixivReader-0.7.1-beta.4-arm64-v8a.apk",
            assets[0].downloadUrl,
        )
        assertEquals(0L, assets[0].sizeBytes)
        assertEquals("PixivReader-0.7.1-beta.4-armeabi-v7a.apk", assets[1].name)
    }

    @Test
    fun `atom selection skips invalid tags and preserves the first equivalent release`() {
        val entries = checker.parseReleasesAtom(
            """
            <feed>
              <entry><id>release/nightly</id></entry>
              <entry><id>release/v1.2.0</id></entry>
              <entry><id>release/v1.2</id><title>duplicate</title></entry>
              <entry><id>release/v1.2.0-rc.4</id></entry>
            </feed>
            """.trimIndent(),
        )
        val latest = requireNotNull(AppUpdateVersion.latest(entries.asSequence()))
        assertEquals("v1.2.0", latest.tagName)
        assertEquals(latest.tagName, latest.name)
        assertTrue(latest.htmlUrl.endsWith("/releases/tag/v1.2.0"))
        assertFalse(latest.isPrerelease)
    }

    @Test
    fun `parseReleasesAtom converts html content to markdown and detects prerelease`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <id>tag:github.com,2008:Repository/1/v0.7.1-beta.4</id>
                <link rel="alternate" type="text/html" href="https://github.com/nichijoux/Pixiv-Reader-MD3/releases/tag/v0.7.1-beta.4"/>
                <title>v0.7.1-beta.4</title>
                <content type="html">&lt;h3&gt;修复&lt;/h3&gt;
            &lt;ul&gt;
            &lt;li&gt;&lt;strong&gt;403 降级&lt;/strong&gt;：支持 &lt;code&gt;releases.atom&lt;/code&gt; 与自动重试&lt;/li&gt;
            &lt;/ul&gt;</content>
              </entry>
              <entry>
                <id>tag:github.com,2008:Repository/1/v0.7.0</id>
                <link rel="alternate" type="text/html" href="https://github.com/nichijoux/Pixiv-Reader-MD3/releases/tag/v0.7.0"/>
                <title>v0.7.0</title>
                <content type="html">&lt;p&gt;正式版发布&lt;/p&gt;</content>
              </entry>
            </feed>
        """.trimIndent()
        val releases = checker.parseReleasesAtom(xml)
        assertEquals(2, releases.size)
        assertEquals("v0.7.1-beta.4", releases[0].tagName)
        assertTrue(releases[0].isPrerelease)
        assertTrue(releases[0].body.contains("### 修复"))
        assertTrue(releases[0].body.contains("- **403 降级**：支持 `releases.atom` 与自动重试"))
        assertEquals("v0.7.0", releases[1].tagName)
        assertFalse(releases[1].isPrerelease)
        assertEquals("正式版发布", releases[1].body)
    }

    // ── 端到端 HTTP 测试（ETag 304 缓存 + 403/429 自动降级） ──

    @Test
    fun `api etag caching reuses release on 304 without failing`() = withMockServer { baseUrl, server ->
        var callCount = 0
        server.createContext("/repos/nichijoux/Pixiv-Reader-MD3/releases/latest") { exchange ->
            callCount++
            if (exchange.requestHeaders.getFirst("If-None-Match") == "\"etag-v1\"") {
                exchange.sendResponseHeaders(304, -1)
            } else {
                val payload = """{"tag_name":"v0.7.0","name":"v0.7.0","body":"notes","html_url":"$baseUrl/tag/v0.7.0"}"""
                    .toByteArray()
                exchange.responseHeaders.add("ETag", "\"etag-v1\"")
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.use { it.write(payload) }
            }
            exchange.close()
        }
        val localChecker = AppUpdateChecker(OkHttpClient(), apiBaseUrl = baseUrl, webBaseUrl = baseUrl)
        val first = runBlocking { localChecker.latestRelease(UpdateChannel.STABLE) }.getOrThrow()
        val second = runBlocking { localChecker.latestRelease(UpdateChannel.STABLE) }.getOrThrow()
        assertEquals(2, callCount)
        assertEquals("v0.7.0", first?.tagName)
        assertEquals("v0.7.0", second?.tagName)
    }

    @Test
    fun `stable channel falls back to web redirect and expanded assets on api 403`() = withMockServer { baseUrl, server ->
        server.createContext("/repos/nichijoux/Pixiv-Reader-MD3/releases/latest") { exchange ->
            val msg = """{"message":"API rate limit exceeded"}""".toByteArray()
            exchange.responseHeaders.add("X-RateLimit-Remaining", "0")
            exchange.sendResponseHeaders(403, msg.size.toLong())
            exchange.responseBody.use { it.write(msg) }
            exchange.close()
        }
        server.createContext("/nichijoux/Pixiv-Reader-MD3/releases/latest") { exchange ->
            exchange.responseHeaders.add("Location", "$baseUrl/nichijoux/Pixiv-Reader-MD3/releases/tag/v0.7.0")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/nichijoux/Pixiv-Reader-MD3/releases/expanded_assets/v0.7.0") { exchange ->
            val html = """
                <a href="/nichijoux/Pixiv-Reader-MD3/releases/download/v0.7.0/PixivReader-0.7.0-arm64-v8a.apk">apk</a>
            """.trimIndent().toByteArray()
            exchange.sendResponseHeaders(200, html.size.toLong())
            exchange.responseBody.use { it.write(html) }
            exchange.close()
        }
        server.createContext("/nichijoux/Pixiv-Reader-MD3/releases.atom") { exchange ->
            val xml = """
                <feed>
                  <entry>
                    <link href="$baseUrl/nichijoux/Pixiv-Reader-MD3/releases/tag/v0.7.0"/>
                    <title>v0.7.0 Stable</title>
                    <content type="html">&lt;h3&gt;新增&lt;/h3&gt;&lt;ul&gt;&lt;li&gt;功能 A&lt;/li&gt;&lt;/ul&gt;</content>
                  </entry>
                </feed>
            """.trimIndent().toByteArray()
            exchange.sendResponseHeaders(200, xml.size.toLong())
            exchange.responseBody.use { it.write(xml) }
            exchange.close()
        }

        val localChecker = AppUpdateChecker(OkHttpClient(), apiBaseUrl = baseUrl, webBaseUrl = baseUrl)
        val release = runBlocking { localChecker.latestRelease(UpdateChannel.STABLE) }.getOrThrow()!!
        assertEquals("v0.7.0", release.tagName)
        assertEquals("v0.7.0 Stable", release.name)
        assertFalse(release.isPrerelease)
        assertTrue(release.body.contains("### 新增"))
        assertTrue(release.body.contains("- 功能 A"))
        assertEquals(1, release.assets.size)
        assertEquals("PixivReader-0.7.0-arm64-v8a.apk", release.assets[0].name)
    }

    @Test
    fun `prerelease channel falls back to releases atom on api 403`() = withMockServer { baseUrl, server ->
        server.createContext("/repos/nichijoux/Pixiv-Reader-MD3/releases") { exchange ->
            exchange.responseHeaders.add("X-RateLimit-Remaining", "0")
            exchange.sendResponseHeaders(403, -1)
            exchange.close()
        }
        server.createContext("/nichijoux/Pixiv-Reader-MD3/releases.atom") { exchange ->
            val xml = """
                <feed>
                  <entry>
                    <link href="$baseUrl/nichijoux/Pixiv-Reader-MD3/releases/tag/v0.7.1-beta.3"/>
                    <title>v0.7.1-beta.3</title>
                    <content type="html">&lt;p&gt;old&lt;/p&gt;</content>
                  </entry>
                  <entry>
                    <link href="$baseUrl/nichijoux/Pixiv-Reader-MD3/releases/tag/v0.7.1-beta.5"/>
                    <title>v0.7.1-beta.5</title>
                    <content type="html">&lt;h3&gt;修复&lt;/h3&gt;&lt;ul&gt;&lt;li&gt;自动降级&lt;/li&gt;&lt;/ul&gt;</content>
                  </entry>
                </feed>
            """.trimIndent().toByteArray()
            exchange.sendResponseHeaders(200, xml.size.toLong())
            exchange.responseBody.use { it.write(xml) }
            exchange.close()
        }
        server.createContext("/nichijoux/Pixiv-Reader-MD3/releases/expanded_assets/v0.7.1-beta.5") { exchange ->
            val html = """
                <a href="/nichijoux/Pixiv-Reader-MD3/releases/download/v0.7.1-beta.5/PixivReader-0.7.1-beta.5-arm64-v8a.apk">apk</a>
            """.trimIndent().toByteArray()
            exchange.sendResponseHeaders(200, html.size.toLong())
            exchange.responseBody.use { it.write(html) }
            exchange.close()
        }

        val localChecker = AppUpdateChecker(OkHttpClient(), apiBaseUrl = baseUrl, webBaseUrl = baseUrl)
        val release = runBlocking { localChecker.latestRelease(UpdateChannel.PRERELEASE) }.getOrThrow()!!
        assertEquals("v0.7.1-beta.5", release.tagName)
        assertTrue(release.isPrerelease)
        assertTrue(release.body.contains("- 自动降级"))
        assertEquals(1, release.assets.size)
    }

    @Test
    fun `rate limited api throws UpdateRateLimitedException when web fallback also fails`() = withMockServer { baseUrl, server ->
        server.createContext("/repos/nichijoux/Pixiv-Reader-MD3/releases/latest") { exchange ->
            exchange.responseHeaders.add("X-RateLimit-Remaining", "0")
            exchange.responseHeaders.add("X-RateLimit-Reset", "1893456000")
            exchange.sendResponseHeaders(403, -1)
            exchange.close()
        }
        server.createContext("/nichijoux/Pixiv-Reader-MD3/releases/latest") { exchange ->
            exchange.sendResponseHeaders(503, -1)
            exchange.close()
        }

        val localChecker = AppUpdateChecker(OkHttpClient(), apiBaseUrl = baseUrl, webBaseUrl = baseUrl)
        val result = runBlocking { localChecker.latestRelease(UpdateChannel.STABLE) }
        assertTrue(result.isFailure)
        val ex = result.exceptionOrNull()
        assertTrue(ex is UpdateRateLimitedException)
        assertEquals(1893456000L, (ex as UpdateRateLimitedException).resetEpochSeconds)
    }

    @Test
    fun `history loads separately from release check and reuses one verified asset across ranges`() = withMockServer { baseUrl, server ->
        val path = "/nichijoux/Pixiv-Reader-MD3/releases/download/v0.8.3/history.json"
        val notes = """
            {"schemaVersion":1,"entries":[
              {"tag":"v0.8.3","notes":"修复"},
              {"tag":"v0.8.2","notes":"手势"},
              {"tag":"v0.8.2-beta.1","notes":"预览"}
            ]}
        """.trimIndent().toByteArray()
        var historyRequests = 0
        server.createContext("/repos/nichijoux/Pixiv-Reader-MD3/releases/latest") { exchange ->
            val payload = """
                {"tag_name":"v0.8.3","body":"本版","assets":[
                    {"name":"history.json","browser_download_url":"$baseUrl$path","size":${notes.size}},
                    {"name":"arm64-v8a.apk","browser_download_url":"$baseUrl/arm64-v8a.apk","size":1}
                ]}
            """.trimIndent().toByteArray()
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }
        server.createContext(path) { exchange ->
            historyRequests++
            exchange.sendResponseHeaders(200, notes.size.toLong())
            exchange.responseBody.use { it.write(notes) }
        }
        val local = AppUpdateChecker(OkHttpClient(), baseUrl, baseUrl)
        runBlocking {
            val release = local.latestRelease().getOrThrow()!!
            assertEquals(0, historyRequests)
            assertEquals(listOf("修复", "手势"), local.fetchHistory(release, "0.8.1")?.map { it.notes })
            assertEquals(listOf("修复"), local.fetchHistory(release, "0.8.2")?.map { it.notes })
            assertEquals(1, historyRequests)
            assertEquals("arm64-v8a.apk", selectApkAsset(release.assets, listOf("arm64-v8a"))?.name)
        }
    }

    @Test
    fun `only an exact history asset for an upgrade may be requested`() = withMockServer { baseUrl, server ->
        var requests = 0
        server.createContext("/") { exchange ->
            requests++
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        val local = AppUpdateChecker(OkHttpClient(), baseUrl, baseUrl)
        val url = "$baseUrl/nichijoux/Pixiv-Reader-MD3/releases/download/v0.8.3/history.json"
        val asset = AppReleaseAsset("history.json", url, 0L)
        val release = AppRelease("v0.8.3", "", "本版", "", listOf(asset))
        runBlocking {
            assertNull(local.fetchHistory(release, "0.8.3"))
            assertNull(local.fetchHistory(release, "0.8.1-dev"))
            assertNull(local.fetchHistory(release.copy(assets = emptyList()), "0.8.1"))
            for (bad in listOf(
                asset.copy(downloadUrl = url.replace("v0.8.3", "v0.8.2")),
                asset.copy(downloadUrl = "$baseUrl/other/history.json"),
                asset.copy(name = "history-v1.json"),
                asset.copy(sizeBytes = ReleaseHistory.MAX_BYTES + 1L),
            )) {
                assertNull(local.fetchHistory(release.copy(assets = listOf(bad)), "0.8.1"))
            }
        }
        assertEquals(0, requests)
    }

    @Test
    fun `web fallback asset is bounded ignores unrelated redirects and retries after failure`() = withMockServer { baseUrl, server ->
        val path = "/nichijoux/Pixiv-Reader-MD3/releases/download/v0.8.3/history.json"
        val local = AppUpdateChecker(OkHttpClient(), baseUrl, baseUrl)
        val assets = local.parseExpandedAssetsHtml("""<a href="$path">history.json</a>""", baseUrl)
        val release = AppRelease("v0.8.3", "", "本版", "", assets)
        val json = """{"schemaVersion":1,"entries":[{"tag":"v0.8.3","notes":"修复"}]}"""
        var attempts = 0
        var redirects = 0
        server.createContext("/unrelated") { exchange ->
            redirects++
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        server.createContext(path) { exchange ->
            when (++attempts) {
                1 -> exchange.sendResponseHeaders(404, -1)
                2 -> {
                    exchange.responseHeaders.add("Location", "$baseUrl/unrelated")
                    exchange.sendResponseHeaders(302, -1)
                }
                else -> {
                    val body = when (attempts) {
                        3 -> json.replace("v0.8.3", "v0.8.2").toByteArray()
                        4 -> ByteArray(ReleaseHistory.MAX_BYTES + 1)
                        5 -> json.replace("\"修复\"", "null").toByteArray()
                        else -> json.toByteArray()
                    }
                    exchange.sendResponseHeaders(200, 0)
                    exchange.responseBody.use { it.write(body) }
                }
            }
            exchange.close()
        }
        runBlocking {
            repeat(5) { assertNull(local.fetchHistory(release, "0.8.2")) }
            assertEquals("本版", release.body)
            assertEquals("修复", local.fetchHistory(release, "0.8.2")?.single()?.notes)
            assertEquals(0, redirects)
        }
    }

    private fun withMockServer(block: (baseUrl: String, server: HttpServer) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            block(baseUrl, server)
        } finally {
            server.stop(0)
        }
    }
}
