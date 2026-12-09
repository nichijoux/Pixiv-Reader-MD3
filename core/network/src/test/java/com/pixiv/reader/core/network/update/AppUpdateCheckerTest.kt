package com.pixiv.reader.core.network.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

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
}
