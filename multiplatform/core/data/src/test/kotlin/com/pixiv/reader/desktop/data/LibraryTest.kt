package com.pixiv.reader.desktop.data

import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.shared.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryTest {
    @get:Rule val folder = TemporaryFolder()

    private fun library(id: Long = 1) = DesktopLibrary(folder.root.toPath(), id)
    private val work = Work(11, Kind.ILLUST, "sample", Creator(77, "Jane"),
        width = 720, height = 960, originals = listOf("https://i.pximg.net/original.jpg"), tags = listOf("花"))
    private val home = Query(Feed.HOME)
    private val history = Query(Feed.HISTORY)

    @Test fun categoryUndoKeepsNewerVisitsOtherAccountsAndReadLater() = runBlocking {
        val art = Query(Feed.HISTORY, contentType = "illust")
        val novels = art.copy(contentType = "novel")
        val later = art.copy(feed = Feed.LATER)
        val book = work.copy(kind = Kind.NOVEL)
        val manga = work.copy(id = 20, kind = Kind.MANGA)
        library(2).use { it.remember(work) }
        library().use { db ->
            db.remember(work)
            db.remember(work, later = true)
            db.remember(manga)
            db.remember(book)
            val removed = db.clearStored(art)
            assertEquals(2, removed.count)
            assertTrue(db.list(art, null).items.isEmpty())
            assertEquals(listOf(book), db.list(novels, null).items)
            assertEquals(listOf(work), db.list(later, null).items)
            db.remember(work.copy(title = "new"))
            removed.restore()
            assertEquals("new", db.list(art, null).items.single { it.id == work.id }.title)
            assertTrue(manga in db.list(art, null).items)
            assertTrue(runCatching { db.clearStored(history) }.isFailure)
        }
        library(2).use { assertEquals(listOf(work), it.list(art, null).items) }
    }

    @Test fun savesOriginalTermsAndRelativeFiltersOnlyOnTheActiveAccount() = runBlocking {
        val query = Query(Feed.SEARCH_NOVELS, "夜空", filters = SearchFilters(
            keywordUsersBucket = 100, durationBucket = "LastWeek", lang = "ja", bodyLengthMin = 600))
        library().use {
            it.markSearch("夜空")
            it.markSearch("星")
            it.removeSearch("星")
            it.setSearchSaved(query, true)
            it.setSearchSaved(query, true)
        }
        library(2).use {
            assertTrue(it.recentSearches().isEmpty())
            assertTrue(it.savedSearches().isEmpty())
        }
        library().use {
            assertEquals(listOf("夜空"), it.recentSearches())
            it.clearSearches()
            assertEquals(listOf(query), it.savedSearches())
            it.setSearchSaved(query, false)
            assertTrue(it.savedSearches().isEmpty())
        }
    }

    @Test fun roundTripAndAccountSeparation() = runBlocking {
        val first = library()
        first.use { db ->
            db.snapshot(home, Page(listOf(work), "cursor"))
            db.remember(work)
            db.remember(work)
            db.remember(work, true)
            db.savePosition(11, "", 41, "remote")
            db.savePosition(11, "/local/private.epub", 93, "local")
            db.save(Preferences(language = "ja", scale = 1.1f))
            db.markSearch("flowers")
        }
        assertTrue(runCatching { first.remember(work) }.isFailure)
        library().use { db ->
            assertEquals(work, db.list(history, null).items.single())
            assertEquals(Page(listOf(work), "cursor"), db.restore(home))
            assertEquals("ja", db.preferences.value.language)
            assertEquals(41, db.position(11, ""))
            assertEquals(93, db.position(11, "/local/private.epub"))
            db.clearHistory()
            assertTrue(db.list(history, null).items.isEmpty())
            assertTrue(db.isLater(work))
        }
        library(2).use { db ->
            assertEquals(0, db.position(11, ""))
            assertTrue(db.recentSearches().isEmpty())
            assertNull(db.restore(home))
            assertFalse(db.isLater(work))
        }
    }

    @Test fun tabletBlockSettingsMergeWithLegacyNamesAndDuplicateRules() = runBlocking {
        val snapshot = library().use { db ->
            db.save(Preferences(mutedTags = listOf("blue"), commentFilterRules = listOf("/test/", "sample"),
                blockedWorks = setOf("novel:3")).withUserBlock(42, "artist|one", true))
            db.exportJson()
        }
        library(2).use { db ->
            db.importJson("""{"schemaVersion":1,"preferences":{"blockedUsers":["42","43|name"],
                "blockedTargets":["illust:43"],"mutedTags":["green"],"commentFilterRules":["sample"]}}""")
            repeat(2) { db.importJson(snapshot) }
            val prefs = db.preferences.value
            assertEquals(setOf(42L, 43L), prefs.blockedUsers.toSet())
            assertEquals(mapOf(42L to "artist|one", 43L to "name"), prefs.blockedNames)
            assertEquals(setOf("novel:3", "illust:43"), prefs.blockedWorks)
            assertEquals(listOf("green", "blue"), prefs.mutedTags)
            assertEquals(listOf("sample", "/test/"), prefs.commentFilterRules)
        }
    }

    @Test fun tabletSettingsKeepOrientationAndQualityAcrossBackup() = runBlocking {
        val exported = library().use { db ->
            db.save(Preferences(
                columns = 5, portraitColumns = 2, bottomNavBarStyle = 1, scale = 1.1f, fontFollowsSystem = false,
                originalQuality = true, thumbQuality = 1, doubleTapBookmark = false, viewerOrientation = 2,
                viewerTapPaging = true, novelDefaultTab = 1, novelDefaultLanguage = 2, followSortMode = 1,
                imageCacheLimit = 2, novelFileTemplate = "{author}-{title}", seriesFileTemplate = "{series}-{id}",
                outputFolder = "private-path",
            ))
            db.exportJson()
        }
        val json = com.google.gson.JsonParser.parseString(exported).asJsonObject.getAsJsonObject("preferences")
        assertEquals(2, json["detailImageQuality"].asInt)
        assertFalse(exported.contains("private-path"))
        library(2).use { db ->
            db.importJson(exported)
            val prefs = db.preferences.value
            assertEquals(2, prefs.imageDisplay(false).resolvedColumns(false))
            assertEquals(5, prefs.imageDisplay(false).resolvedColumns(true))
            assertTrue(prefs.imageDisplay(false).shouldUseOriginalDetail())
            assertFalse(prefs.imageDisplay(false).doubleTapBookmark)
            assertFalse(prefs.useSystemFontScale)
            assertEquals(1, prefs.bottomNavBarStyle)
            assertEquals(2, prefs.viewerOrientation)
            assertTrue(prefs.viewerTapPaging)
            assertEquals(1, prefs.thumbQuality)
            assertEquals(2, prefs.novelDefaultLanguage)
            assertEquals(1, prefs.novelDefaultTab)
            assertEquals(1, prefs.followSortMode)
            assertEquals(2, prefs.imageCacheLimit)
            assertEquals("{author}-{title}", prefs.novelFileTemplate)
            assertEquals("{series}-{id}", prefs.seriesFileTemplate)
            assertEquals("", prefs.outputFolder)
            db.importJson("""{"schemaVersion":1,"preferences":{"detailImageQuality":1}}""")
            assertFalse(db.preferences.value.imageDisplay(false).shouldUseOriginalDetail())
            assertTrue(db.preferences.value.imageDisplay(true).shouldUseOriginalDetail())
        }
        library(2).use { db -> assertTrue(db.preferences.value.originalWifiOnly) }
    }

    @Test fun initialThemeAndLanguageApplyOnlyToNewAccounts() = runBlocking {
        library(7).use { db -> db.save(Preferences(theme = "light", language = "ja")) }
        library(0).use { db ->
            assertFalse(db.appearanceReady.value)
            db.save(Preferences(authorFolders = false, privateFavorites = true))
            db.finishAppearance("dark", "en")
            assertTrue(db.appearanceReady.value)
            assertEquals("en", db.preferences.value.language)
            db.finishAppearance("light", "zh")
            assertEquals("dark", db.preferences.value.theme)
        }
        library(7).use { db ->
            assertEquals("light", db.preferences.value.theme)
            assertEquals("ja", db.preferences.value.language)
        }
        library(8).use { db ->
            assertTrue(db.appearanceReady.value)
            assertEquals("dark", db.preferences.value.theme)
            assertEquals("en", db.preferences.value.language)
            assertTrue(db.preferences.value.authorFolders)
            assertFalse(db.preferences.value.privateFavorites)
        }
    }

    @Test fun oldPreferencesKeepColumnsAndScaleOnFirstOpen() {
        val old = com.google.gson.Gson().fromJson(
            """{"columns":3,"scale":1.25,"originalQuality":true}""", Preferences::class.java,
        ).normalized()
        assertEquals(3, old.effectivePortraitColumns)
        assertEquals(3, old.columns)
        assertFalse(old.useSystemFontScale)
        assertEquals(1.25f, old.scale)
        assertTrue(old.doubleTapBookmark)
        assertTrue(old.imageDisplay(false).shouldUseOriginalDetail())
        assertTrue(old.copy(columns = 5, portraitColumns = 0).imageDisplay(false).resolvedColumns(false) == null)
    }

    @Test fun readsAndroidV1AndPreservesPortableFields() = runBlocking {
        val fixture = """{"schemaVersion":1,"browseHistory":[null,{"targetType":"illust","targetId":13,
            "payloadJson":"{\"id\":13,\"width\":128,\"height\":256,\"bookmarks\":8}"}],
            "preferences":{"themeMode":2,"readerFontSize":99,"appLanguage":"zh-TW","proxyHost":"ignored"},
            "readingProgress":[{"novelId":44,"charOffset":222,"percentage":32,"chapterOrder":4,"seriesId":6,"updatedAt":42}]}"""
        val transfer = library().use { db ->
            db.save(Preferences(outputFolder = "/private/path", proxyHost = "private.host"))
            db.importJson(fixture)
            assertEquals(222, db.position(44, ""))
            assertEquals(32, db.readingPlace(44, "")?.percentage)
            assertEquals(4, db.readingPlace(44, "")?.chapterOrder)
            assertEquals(6L, db.readingPlace(44, "")?.seriesId)
            assertEquals(128, db.list(history, null).items.single().width)
            assertEquals(8, db.list(history, null).items.single().favorites)
            assertEquals("dark", db.preferences.value.theme)
            assertEquals(24, db.preferences.value.readerSize)
            assertEquals("private.host", db.preferences.value.proxyHost)
            db.savePosition(44, "/local/private.txt", 35, "local")
            db.remember(work, true)
            db.remember(work.copy(kind = Kind.NOVEL, wordCount = 60_000))
            db.markSearch("tag")
            assertTrue(runCatching { db.importJson("""{"schemaVersion":2}""") }.isFailure)
            assertTrue(runCatching { db.importJson("{") }.isFailure)
            db.exportJson()
        }
        assertFalse(transfer.contains("private"))
        assertFalse(transfer.contains("local"))
        library(2).use { db ->
            db.importJson(transfer)
            val restored = db.list(history, null).items
            assertEquals(2, restored.size)
            assertEquals(60_000, restored.first { it.isNovel }.wordCount)
            assertEquals(work, db.list(Query(Feed.LATER), null).items.single())
            assertEquals(222, db.position(44, ""))
            assertEquals(32, db.readingPlace(44, "")?.percentage)
            assertEquals(4, db.readingPlace(44, "")?.chapterOrder)
            assertEquals(6L, db.readingPlace(44, "")?.seriesId)
            assertEquals(0, db.position(44, "/local/private.txt"))
            assertEquals(listOf("tag"), db.recentSearches())
        }
    }

    @Test fun importsNewestSnapshotsAndRejectsLocalFileUrls() = runBlocking {
        val old = """{"schemaVersion":1,"browseHistory":[
            {"targetType":"illust","targetId":11,"title":"old","viewedAt":1},
            {"targetType":"illust","targetId":12,"title":"first","viewedAt":2,"coverUrl":"file:///private/image",
             "payloadJson":"{\"originalUrls\":[\"https://i.pximg.net.attacker.example/o\"],\"isR18\":true,\"isAi\":true}"},
            {"targetType":"illust","targetId":12,"title":"tie","viewedAt":2},
            {"targetType":"illust","targetId":12,"title":"last","viewedAt":1}],
            "readLater":[{"targetType":"illust","targetId":11,"title":"old","addedAt":4}],
            "searchHistory":[{"keyword":"one","searchedAt":1}],
            "readingProgress":[{"novelId":11,"charOffset":4,"updatedAt":1},
                {"novelId":22,"charOffset":4,"updatedAt":2},{"novelId":22,"charOffset":8,"updatedAt":2},
                {"novelId":22,"charOffset":12,"updatedAt":1}]}"""
        library().use { db ->
            db.savePosition(11, "", 300, "new")
            db.savePosition(11, "local", 60, "new")
            db.remember(work.copy(kind = Kind.MANGA))
            db.remember(work, true)
            db.markSearch("one")
            db.importJson(old)
            db.importJson(old)
            assertEquals(300, db.position(11, ""))
            assertEquals(60, db.position(11, "local"))
            assertEquals(8, db.position(22, ""))
            val rows = db.list(history, null).items
            assertEquals(2, rows.size)
            assertEquals(Kind.MANGA, rows[0].kind)
            assertEquals("first", rows[1].title)
            assertTrue(rows[1].ai && rows[1].adult)
            assertEquals(work, db.list(Query(Feed.LATER), null).items.single())
            assertTrue(db.isLater(work.copy(kind = Kind.MANGA)))
            assertNull(rows[1].cover)
            assertTrue(rows[1].originals.isEmpty())
            val search = com.google.gson.JsonParser.parseString(db.exportJson()).asJsonObject
                .getAsJsonArray("searchHistory").single().asJsonObject
            assertTrue(search.get("searchedAt").asLong > 1L)
            assertFalse(db.exportJson().contains("attacker"))
        }
    }

    @Test fun loginNetworkIsSharedWithoutSharingPersonalSettings() = runBlocking {
        library(0).use { db ->
            db.save(Preferences(proxyHost = "127.0.0.1", proxyPort = 1080, socks = true, mirror = "Foo.Example", language = "ja"))
        }
        library(9).use { db ->
            val prefs = db.preferences.value
            assertEquals("127.0.0.1", prefs.proxyHost)
            assertEquals("foo.example", prefs.mirror)
            assertEquals(1080, prefs.proxyPort)
            assertTrue(prefs.socks)
            assertEquals("system", prefs.language)
            db.save(Preferences())
        }
        library(0).use { db ->
            assertEquals("", db.preferences.value.proxyHost)
            assertEquals("ja", db.preferences.value.language)
        }
    }

    @Test fun closingImmediatelyKeepsTheLastPositionOfEachSource() = runBlocking {
        library().use { db ->
            db.savePosition(43, "", 22, "chapter")
            db.flushPositions()
            repeat(50) { db.savePosition(43, "", 300 + it, "chapter") }
            db.savePosition(43, "/local/book", 40, "copy")
            assertEquals(349, db.position(43, ""))
        }
        library().use { db ->
            assertEquals(349, db.position(43, ""))
            assertEquals(40, db.position(43, "/local/book"))
        }
    }

    @Test fun migrateInitialDesktopDatabaseAndKeepEachReadingSource() = runBlocking {
        library().close()
        val path = folder.root.toPath().resolve("accounts/1/library.db")
        java.sql.DriverManager.getConnection("jdbc:sqlite:$path").use { db ->
            db.update("DROP TABLE positions")
            db.update("""CREATE TABLE positions (id INTEGER NOT NULL, source TEXT NOT NULL, offset INTEGER NOT NULL,
                title TEXT NOT NULL, stamp INTEGER NOT NULL, PRIMARY KEY(id, source))""")
            db.update("INSERT INTO positions VALUES(5, '', 147, 'before', 1)")
            db.update("PRAGMA user_version=1")
        }
        val local = folder.newFile("book.epub")
        val offline = ReadingPlace(5, local.absolutePath, 57, "copy", 11)
        library().use { db ->
            assertEquals(147, db.recentReading().single().offset)
            db.savePosition(offline)
            db.savePosition(5, "image:original", 3, "comic")
            db.savePosition(6, folder.root.resolve("lost.txt").absolutePath, 30, "lost")
            assertEquals(listOf("copy", "before"), db.recentReading().map { it.title })
            assertFalse(db.exportJson().contains("book.epub"))
            db.clearOnlinePositions()
            assertNull(db.readingPlace(5, ""))
            assertEquals(3, db.position(5, "image:original"))
            assertEquals(offline, db.recentReading().single())
        }
        library(2).use { assertTrue(it.recentReading().isEmpty()) }
        library().use { db ->
            assertEquals(offline, db.recentReading().single())
            db.removePosition(5, local.absolutePath)
            assertTrue(db.recentReading().isEmpty())
            assertTrue(local.isFile)
        }
    }

    @Test fun cacheResetRetainsProgressFilesSearchesAndSeparateOwners() = runBlocking {
        val url = "https://i.pximg.net/c/540x540_70/img-master/img/2026/01/01/00/00/00/11_p0_master1200.jpg"
        val bytes = byteArrayOf(1, 2, 3, 4)
        val file = folder.newFile("saved.jpg").apply { writeBytes(bytes) }
        val key = DownloadKey("illust", 11, "original")
        for (owner in 1L..2L) library(owner).use { db ->
            db.previews.write(url, bytes, db.previews.generation)
            db.snapshot(home, Page(listOf(work)))
        }
        library().use { db ->
            db.remember(work)
            db.markSearch("stars")
            db.savePosition(11, "", 54, work.title)
            db.put(Download(key, work, 1, "done", 1f, listOf(file.absolutePath)))
            val usage = db.storageUsage()
            assertEquals(4L, usage.downloads)
            assertEquals(4L, usage.cache)
            assertEquals(0L, db.cleanUnused())
            assertNotNull(db.restore(home))
            val old = db.previews.generation
            db.clearCache()
            db.previews.write(url, bytes, old)
            assertEquals(0L, db.storageUsage().cache)
            assertNull(db.restore(home))
            assertEquals(54, db.position(11, ""))
            assertEquals(listOf("stars"), db.recentSearches())
            assertEquals(listOf(work), db.list(history, null).items)
            assertEquals(key, db.queue().single().key)
            assertArrayEquals(bytes, file.readBytes())
        }
        library(2).use { db ->
            assertNotNull(db.restore(home))
            assertArrayEquals(bytes, db.previews.read(url))
        }
    }

    @Test fun previewLimitEvictsLeastRecentlyUsedAndCleanupRechecksTheClock() = runBlocking {
        var time = 0L
        val base = "https://i.pximg.net/img-master/img/2026/01/01/00/00/00"
        val raw = byteArrayOf(1, 2, 3, 4)
        DesktopPreviews(folder.root.toPath().resolve("preview.db")) { time++ }.use { db ->
            db.resize(8L)
            for (url in listOf("$base/1.jpg?x=1", "$base/1.jpg#hash", "http://i.pximg.net/img-master/1.jpg",
                "https://other.example/img-master/1.jpg", "https://i.pximg.net/img-original/1.jpg")) {
                db.write(url, raw, db.generation)
                assertNull(db.read(url))
            }
            assertEquals(0L to 0L, db.usage())
            db.write("$base/1.jpg", raw, db.generation)
            db.write("$base/2.jpg", raw, db.generation)
            assertArrayEquals(raw, db.read("$base/1.jpg"))
            db.write("$base/3.jpg", raw, db.generation)
            assertNull(db.read("$base/2.jpg"))
            time += 31L * 86_400_000
            assertEquals(8L to 8L, db.usage())
            assertArrayEquals(raw, db.read("$base/1.jpg"))
            assertEquals(4L, db.clear(onlyExpired = true))
            assertNull(db.read("$base/3.jpg"))
            assertArrayEquals(raw, db.read("$base/1.jpg"))
            db.resize(2L)
            assertEquals(0L to 0L, db.usage())
        }
    }

    @Test fun downloadKeysAndPageBoundaries() = runBlocking {
        val key = DownloadKey("illust", 11, "jpg")
        val row = Download(key, work, 1, "queued", 0f)
        library().use { db ->
            db.put(row)
            db.put(row.copy(key = key.copy(scope = "p2")))
            assertTrue(runCatching { db.put(row.copy(owner = 8)) }.isFailure)
            repeat(42) { db.remember(work.copy(id = it + 1L)) }
            val page = db.list(history, null)
            assertEquals(40, page.items.size)
            val end = db.list(history, page.cursor)
            assertNull(end.cursor)
            assertEquals(42, (page.items + end.items).distinctBy { it.id }.size)
        }
        library().use { db ->
            assertEquals(2, db.queue().size)
            db.remove(key)
            assertEquals("p2", db.queue().single().key.scope)
        }
        library(2).use { assertTrue(it.queue().isEmpty()) }
    }
}
