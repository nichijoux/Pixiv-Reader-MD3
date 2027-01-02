package com.pixiv.reader.desktop.data

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.pixiv.reader.core.common.model.BackupReadingProgressItem
import com.pixiv.reader.core.common.model.LocalBackupDocument
import com.pixiv.reader.core.common.model.encodeBackup
import com.pixiv.reader.core.datastore.AccountFlag
import com.pixiv.reader.core.network.session.NetworkForm
import com.pixiv.reader.core.novel.parser.TxtNovelParser
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.shared.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.sql.Connection
import java.sql.DriverManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class LibraryTest {
    @get:Rule val folder = TemporaryFolder()

    private fun library(id: Long = 1) = DesktopLibrary(folder.root.toPath(), id)
    private fun <T> database(block: Connection.() -> T): T =
        DriverManager.getConnection("jdbc:sqlite:${folder.root.resolve("accounts/1/library.db")}").use(block)

    private val work = Work(11, Kind.ILLUST, "sample", Creator(77, "Jane"),
        width = 720, height = 960, originals = listOf("https://i.pximg.net/original.jpg"), tags = listOf("花"))
    private val home = Query(Feed.HOME)
    private val history = Query(Feed.HISTORY)

    @Test fun accountFlagsPublishCommittedValuesOutsideSettingsAndBackup() = runBlocking {
        val flag = AccountFlag.RankingMultiPageOnly
        val other = AccountFlag("test_second", default = true)
        library().use { db ->
            val flags = db.accountFlags
            assertTrue(flags.observe(other).first())
            flags.set(other, false)
            val changes = withTimeout(5_000) {
                flags.observe(flag).onEach { if (!it) flags.set(flag, true) }.take(2).toList()
            }
            assertEquals(listOf(false, true), changes)
            db.save(Preferences(language = "ja"))
            val backup = db.exportJson()
            assertFalse(backup.contains(flag.name))
            assertFalse(backup.contains(other.name))
            library(2).use { second ->
                second.importJson(backup)
                assertFalse(second.accountFlags.observe(flag).first())
                assertTrue(second.accountFlags.observe(other).first())
            }
        }
        library().use { db ->
            assertTrue(db.accountFlags.observe(flag).first())
            assertFalse(db.accountFlags.observe(other).first())
            assertEquals("ja", db.preferences.value.language)
        }
    }

    @Test fun rankingSlotsStayOutOfSerializedPagesAndReopenedSnapshots() = runBlocking {
        val projected = rankedWorks(listOf(null, work.copy(id = 0), work, null), "more", { item, _ -> item }) { it }
        assertEquals(listOf(null, null, work, null), projected.rankSlots)
        val visible = Page(listOf(work), "more")
        val gson = com.google.gson.Gson()
        assertEquals(gson.toJson(visible), gson.toJson(projected))
        library().use { it.snapshot(home, projected) }
        database {
            val payload = query("SELECT payload FROM config WHERE name LIKE 'snapshot:%'") { it.getString(1) }.single()
            assertEquals(JsonParser.parseString(gson.toJson(visible)), JsonParser.parseString(payload))
        }
        library().use { assertEquals(visible, it.restore(home)) }
    }

    @Test fun offlineFirstPageReopensOnlyWithTheSameRulesAndOmitsHiddenPayloads() = runBlocking {
        val rules = Preferences(hideAi = true, mutedTags = listOf("tree", "Cloud"), blockedUsers = listOf(88, 99),
            blockedWorks = setOf("illust:13"))
        val hidden = work.copy(id = 12, title = "hidden")
        val page = Page(listOf(work, hidden.copy(ai = true), hidden.copy(id = 13), hidden.copy(id = 14, adult = true),
            hidden.copy(id = 15, creator = Creator(88, "blocked")), hidden.copy(id = 16, tags = listOf(" CLOUD "))), "more")
        library().use { db ->
            db.save(rules)
            db.snapshot(home, page)
        }
        database {
            val (name, payload) = query("SELECT name,payload FROM config WHERE name LIKE 'snapshot:%'") {
                it.getString(1) to it.getString(2)
            }.single()
            assertFalse(name.contains("cloud", ignoreCase = true))
            assertFalse(payload.contains("hidden"))
        }
        library().use { db ->
            db.save(rules.copy(mutedTags = listOf("cloud", "TREE"), blockedUsers = listOf(99, 88), language = "ja"))
            assertEquals(Page(listOf(work), "more"), db.restore(home))
            db.save(rules.copy(hideAi = false))
            assertNull(db.restore(home))
            db.snapshot(home, Page(listOf(work), "new"))
            db.save(rules)
            assertNull(db.restore(home))
            db.snapshot(home, Page(listOf(work)))
            db.snapshot(home, Page(listOf(hidden.copy(adult = true))))
            assertNull(db.restore(home))
        }
    }

    @Test fun oldCardsMissingOwnerAndTagsCanReopenOfflineWithoutReplacingThePayload() = runBlocking {
        val raw = """{"id":11,"kind":"ILLUST","width":720,"height":960,"pages":[null,"large"],"tags":null}"""
        library().use { db ->
            db.snapshot(home, Page(listOf(work), "next"))
            db.remember(work)
        }
        database {
            update("UPDATE cards SET payload=?", raw)
            update("UPDATE config SET payload=? WHERE name LIKE 'snapshot:%'",
                """{"items":[null,{},$raw],"cursor":"next"}""")
        }
        library().use { db ->
            val stored = db.list(history, null).items.single()
            assertEquals(Kind.ILLUST, stored.kind)
            assertEquals(Creator(0, ""), stored.creator)
            assertEquals(listOf("large"), stored.pages)
            assertEquals(720, stored.width)
            assertEquals(960, stored.height)
            assertTrue(stored.allowedBy(Preferences()))
            assertEquals(Page(listOf(stored), "next"), db.restore(home))
            assertTrue(db.exportJson().contains("960"))
        }
        database { assertEquals(raw, query("SELECT payload FROM cards") { it.getString(1) }.single()) }
    }

    @Test fun unmarkedDesktopSnapshotCannotSupplyItemsOrACursor() = runBlocking {
        val gson = com.google.gson.Gson()
        library().use { db ->
            database {
                update("INSERT INTO config VALUES(?,?)", "snapshot:${gson.toJson(home)}", gson.toJson(Page(listOf(work), "old")))
            }
            assertNull(db.restore(home))
            db.snapshot(home, Page(listOf(work), "fresh"))
            assertEquals(Page(listOf(work), "fresh"), db.restore(home))
        }
        database {
            assertEquals(1, query("SELECT COUNT(*) FROM config WHERE name LIKE 'snapshot:%'") { it.getInt(1) }.single())
        }
    }

    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/$name-v1.json")).readText()

    @Test fun legacyCredentialsAreExcludedAfterReopening() = runBlocking {
        library().use { it.importJson(fixture("credentials")) }
        library().use { db ->
            assertEquals("ja", db.preferences.value.language)
            assertEquals("", db.preferences.value.proxyHost)
            assertEquals("", db.preferences.value.outputFolder)
            val exported = db.exportJson()
            assertFalse(exported.contains("fake-"))
            assertFalse(exported.contains("saucenaoApiKey"))
            val prefs = JsonParser.parseString(exported).asJsonObject.getAsJsonObject("preferences")
            assertEquals("ja", prefs["appLanguage"].asString)
        }
    }

    @Test fun androidV1RestoresBothCardFormatsAndKeepsNewerRows() = runBlocking {
        library().use { db ->
            db.importJson(fixture("android"))
            repeat(2) { db.importJson(fixture("legacy")) }
            val rows = db.list(history, null).items
            assertEquals(listOf("new", "海"), rows.map { it.title })
            assertEquals(720 to 960, rows.last().let { it.width to it.height })
            val later = db.list(Query(Feed.LATER), null).items.single()
            assertEquals(600 to 800, later.width to later.height)
            assertEquals(Kind.MANGA, later.kind)
            assertEquals(2, later.pageCount)
            assertEquals(Creator(9, "Iris"), later.creator)
            assertEquals(listOf("sky"), later.tags)
            assertEquals("https://i.pximg.net/52.jpg", later.cover)
            assertEquals(700, db.position(63, ""))
            assertEquals(listOf("山"), db.recentSearches())
            assertEquals(listOf("cloud"), db.preferences.value.mutedTags)
            assertEquals(mapOf(77L to "Artist"), db.preferences.value.blockedNames)
        }
    }

    @Test fun desktopBackupHasAlreadyAppliedTheFullPortableProjection() = runBlocking {
        library().use { db ->
            val image = "https://i.pximg.net/11.jpg"
            val marked = "$image?token=private-query#private-fragment"
            val source = work.copy(
                cover = marked, creator = work.creator.copy(avatar = "$image#private-avatar"),
                pageCount = 3, originals = listOf("file:///private-file", marked, "https://private-link.invalid/1"),
            )
            db.remember(source)
            db.remember(source, later = true)
            val raw = db.exportJson()
            assertFalse(raw.contains("private-"))
            val gson = Gson()
            val document = gson.fromJson(raw, LocalBackupDocument::class.java)
            assertEquals(image, document.browseHistory!!.single().coverUrl)
            val payload = JsonParser.parseString(document.readLater!!.single().payloadJson).asJsonObject
            assertEquals(listOf("", image, ""), payload["originalUrls"].asJsonArray.map { it.asString })
            assertEquals(JsonParser.parseString(gson.encodeBackup(document)), JsonParser.parseString(raw))
        }
    }

    @Test fun desktopExportMatchesAndroidInputAfterRestart() = runBlocking {
        library().use { db ->
            db.save(Preferences(outputFolder = "private-directory", proxyHost = "private-proxy"))
            db.savePosition(63, "private-path", 5, "private-file")
            db.importJson(fixture("android"))
            with(db.preferences.value) {
                assertEquals(.75f, scale)
                assertEquals(24, readerSize)
                assertEquals(1f, lineSpacing)
            }
        }
        library().use { db ->
            val raw = db.exportJson()
            assertFalse(raw.contains("private-"))
            val actual = JsonParser.parseString(raw).asJsonObject
            val expected = JsonParser.parseString(fixture("desktop")).asJsonObject
            assertTrue(actual["exportedAt"].asLong > 100)
            actual.add("exportedAt", expected["exportedAt"])
            assertEquals(expected, actual)
        }
        library(2).use { db ->
            db.importJson(fixture("desktop"))
            assertEquals(700, db.position(63, ""))
            assertEquals(0, db.position(63, "private-path"))
            assertEquals("", db.preferences.value.outputFolder)
        }
    }

    @Test fun backupRetainsOnlyUneditedPortableDisplayValues() = runBlocking {
        library().use { db ->
            db.importJson(fixture("android"))
            db.importJson(fixture("legacy"))
            db.save(db.preferences.value.copy(language = "ja", readerSize = 19))
        }
        library().use { db ->
            fun prefs(json: String) = JsonParser.parseString(json).asJsonObject.getAsJsonObject("preferences")
            val changed = prefs(db.exportJson())
            assertEquals(.6f, changed["appFontScale"].asFloat)
            assertEquals(19f, changed["readerFontSize"].asFloat)
            assertEquals(2f, changed["readerLineSpacing"].asFloat)
            db.save(db.preferences.value.copy(scale = 1.25f, lineSpacing = .75f))
            val edited = prefs(db.exportJson())
            assertEquals(1.25f, edited["appFontScale"].asFloat)
            assertEquals(.75f, edited["readerLineSpacing"].asFloat)
            db.importJson("""{"schemaVersion":1,"preferences":{"readerFontSize":17.5,"appFontScale":0.1,"readerLineSpacing":99}}""")
            val bounded = prefs(db.exportJson())
            assertEquals(17, db.preferences.value.readerSize)
            assertEquals(17.5f, bounded["readerFontSize"].asFloat)
            assertEquals(.75f, bounded["appFontScale"].asFloat)
            assertEquals(1f, bounded["readerLineSpacing"].asFloat)
        }
    }

    @Test fun undoCannotRestoreLegacyMangaOverNewerVisitOrClearForeignKinds() = runBlocking {
        val art = Query(Feed.HISTORY, contentType = "illust")
        library().use { db ->
            db.remember(work.copy(id = 99, kind = Kind.ARTICLE))
            db.remember(work.copy(kind = Kind.MANGA, title = "old"))
            database { update("UPDATE cards SET kind='MANGA' WHERE id=11") }
            val removed = db.clearStored(art)
            assertEquals(1, removed.count)
            db.remember(work.copy(title = "new"))
            removed.undo()
            assertEquals(listOf("new"), db.list(art, null).items.map { it.title })
            assertEquals(setOf(11L, 99L), db.list(history, null).items.map { it.id }.toSet())
        }
    }

    @Test fun onlyLoadedRevisitsKeepOrderAndStoredCategoriesStaySeparate() = runBlocking {
        val images = history.copy(contentType = "illust")
        val books = history.copy(contentType = "novel")
        val later = images.copy(feed = Feed.LATER)
        library().use { db ->
            val imageVersion = db.storedChanges(images)
            val bookVersion = db.storedChanges(books)
            val laterVersion = db.storedChanges(later)
            val novel = work.copy(kind = Kind.NOVEL)
            db.remember(work.copy(kind = Kind.MANGA))
            db.remember(work.copy(id = 12))
            db.remember(novel)
            db.remember(novel.copy(id = 12))
            val before = imageVersion.value to bookVersion.value
            db.remember(work.copy(kind = Kind.UGOIRA, title = "new"), fromHistory = true)
            db.remember(novel.copy(title = "updated"), fromHistory = true)
            assertEquals(before, imageVersion.value to bookVersion.value)
            assertEquals("new", db.list(images, null).items.first().title)
            assertEquals("updated", db.list(books, null).items.first().title)
            assertEquals(0L, laterVersion.value)
            assertTrue(db.containsStored(images, work.id))
            assertFalse(db.containsStored(later, work.id))

            val remove = requireNotNull(db.changeLater(work, true))
            val added = laterVersion.value
            assertTrue(added > 0L)
            assertEquals(before, imageVersion.value to bookVersion.value)
            assertTrue(db.containsStored(later.copy(contentType = "manga"), work.id))
            remove()
            assertTrue(laterVersion.value > added)
            assertFalse(db.containsStored(later, work.id))
            val afterRemoval = laterVersion.value
            remove()
            assertEquals(afterRemoval, laterVersion.value)

            val cleared = db.clearStored(images)
            val empty = imageVersion.value
            assertTrue(empty > before.first)
            assertEquals(before.second, bookVersion.value)
            assertFalse(db.containsStored(images, work.id))
            assertTrue(db.containsStored(books, work.id))
            assertEquals(0, db.clearStored(images).count)
            assertEquals(empty, imageVersion.value)
            cleared.undo()
            assertTrue(imageVersion.value > empty)
            assertTrue(db.containsStored(images, work.id))
            val restored = imageVersion.value
            db.remember(work)
            assertTrue(imageVersion.value > restored)
            val external = imageVersion.value
            db.remember(work.copy(id = 13), fromHistory = true)
            assertTrue(imageVersion.value > external)
        }
    }

    @Test fun laterAliasesShareStateAndRetainTheLatestPayloadWhenUndoIsStale() = runBlocking {
        library().use { db ->
            db.remember(work.copy(kind = Kind.MANGA), later = true)
            database { update("UPDATE cards SET kind='MANGA' WHERE id=11") }
            assertTrue(db.isLater(work))
            assertNull(db.changeLater(work, true))
            val restore = requireNotNull(db.changeLater(work, false))
            db.remember(work.copy(kind = Kind.UGOIRA, title = "new"), later = true)
            val changes = db.storedChanges(Query(Feed.LATER, contentType = "illust"))
            val before = changes.value
            restore()
            assertEquals(before, changes.value)
            assertEquals("new", db.list(Query(Feed.LATER, contentType = "illust"), null).items.single().title)
            database { assertEquals(1, query("SELECT COUNT(*) FROM cards") { it.getInt(1) }.single()) }
        }
    }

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
            removed.undo()
            assertEquals("new", db.list(art, null).items.single { it.id == work.id }.title)
            assertTrue(manga in db.list(art, null).items)
            assertTrue(runCatching { db.clearStored(history) }.isFailure)
        }
        library(2).use { assertEquals(listOf(work), it.list(art, null).items) }
    }

    @Test fun savedConditionsIgnoreBrokenRowsAndDropStaleDatesWithoutChangingOtherTerms() = runBlocking {
        val old = """[null,{"feed":"SEARCH_NOVELS","text":"  山  ","filters":{"durationBucket":"LastWeek",
            "aiType":1,"sort":null,"startDate":"2000-01-01"}},{"feed":"SEARCH_NOVELS","text":"山",
            "filters":{"durationBucket":"LastWeek","aiType":"HUMAN_ONLY"}},{"feed":"HOME","text":"ignore"}]"""
        library().use { db ->
            database { update("INSERT INTO config VALUES('savedSearches',?)", old) }
            val search = db.savedSearches().single()
            assertEquals("山", search.text)
            val filters = requireNotNull(search.filters)
            assertEquals("LastWeek", filters.durationBucket)
            assertNull(filters.startDate)
            assertEquals("HUMAN_ONLY", filters.aiType.name)
            db.setSearchSaved(search.copy(feed = Feed.SEARCH), true)
            db.markSearch(" 山 ")
            db.markSearch("山")
            assertEquals(listOf("山"), db.recentSearches())
            db.clearSearches()
            assertEquals(listOf(Feed.SEARCH, Feed.SEARCH_NOVELS), db.savedSearches().map { it.feed })
            db.setSearchSaved(search, false)
            assertEquals(Feed.SEARCH, db.savedSearches().single().feed)
        }
    }

    @Test fun portableAliasesAndSavedSearchesMergeWithoutShiftingPagesOrReplacingLocalValues() = runBlocking {
        val existing = Query(Feed.SEARCH, "山", filters = SearchFilters())
        val output = library().use { db ->
            db.setSearchSaved(existing, true)
            db.savePosition(83, "/isolated/test", 700, "local")
            repeat(2) { db.importJson(fixture("portable")) }
            val image = db.list(history.copy(contentType = "illust"), null).items.single()
            assertEquals("old manga", image.title)
            assertEquals(Kind.MANGA, image.kind)
            assertEquals(listOf("", "https://i.pximg.net/41_p1.jpg", ""), image.originals)
            assertEquals(listOf("", "https://i.pximg.net/52_p1.jpg"), db.list(Query(Feed.LATER), null).items.single().originals)
            assertEquals(2, db.list(history, null).items.size)
            assertEquals(5, db.position(83, ""))
            assertEquals(700, db.position(83, "/isolated/test"))
            assertEquals(listOf("海"), db.recentSearches())
            assertEquals(listOf("山", "海"), db.savedSearches().map { it.text })
            assertEquals("示例|作者", db.preferences.value.blockedNames[77])
            db.exportJson()
        }
        assertFalse(output.contains("drop-local"))
        assertFalse(output.contains("2010-01-01"))
        library(2).use { db ->
            repeat(2) { db.importJson(output) }
            assertEquals(listOf(Feed.SEARCH, Feed.SEARCH_NOVELS), db.savedSearches().map { it.feed })
            assertEquals("LastWeek", db.savedSearches().last().filters?.durationBucket)
            assertEquals(0, db.position(83, "/isolated/test"))
            assertEquals(5, db.position(83, ""))
        }
    }

    @Test fun restoringMoreThanOnePositionBatchKeepsNullsAndNewerLocalEdits() = runBlocking {
        library().use { db ->
            val cover = "https://i.pximg.net/cover.jpg"
            val rows = (1L..901L).map { id ->
                BackupReadingProgressItem(id, title = "小说$id", coverUrl = cover.takeIf { id % 2L == 1L },
                    charOffset = id.toInt(), updatedAt = 5)
            }
            val positions = rows + rows.first().copy(charOffset = 17)
            val json = Gson().encodeBackup(LocalBackupDocument(readingProgress = positions))
            db.savePosition(2, "", 40, "local")
            repeat(2) { db.importJson(json) }
            assertEquals(17, db.position(1, ""))
            assertEquals(40, db.position(2, ""))
            assertEquals(cover, db.readingPlace(3, "")?.coverUrl)
            assertNull(db.readingPlace(4, "")?.coverUrl)
            assertEquals(901, db.position(901, ""))
            val removed = requireNotNull(db.clearOnlinePositions())
            assertEquals(901, removed.count)
            db.savePosition(3, "", 22, "new")
            removed.undo()
            assertEquals(22, db.position(3, ""))
            assertEquals(901, db.position(901, ""))
        }
    }

    @Test fun failedBackupTransactionCannotChangeCardsOrPreferences() = runBlocking {
        library().use { db ->
            val original = db.preferences.value
            database { update("CREATE TRIGGER failImport BEFORE INSERT ON searches BEGIN SELECT RAISE(ABORT, 'fixture'); END") }
            assertTrue(runCatching { db.importJson(fixture("android")) }.isFailure)
            assertEquals(original, db.preferences.value)
            assertTrue(db.list(history, null).items.isEmpty())
            assertTrue(db.list(Query(Feed.LATER), null).items.isEmpty())
            assertTrue(db.recentReading().isEmpty())
            database { update("DROP TRIGGER failImport") }
            db.importJson(fixture("android"))
            assertEquals(700, db.position(63, ""))
        }
    }

    @Test fun undoPreservesNewerTermsAndBackwardReadingAcrossLegacyKeys() = runBlocking {
        val path = folder.newFile("reading.txt").absolutePath
        library().use { db ->
            db.markSearch("夜空")
            val removed = db.clearSearches()
            db.markSearch("夜空")
            database { update("UPDATE searches SET stamp=1 WHERE term=?", "夜空") }
            assertTrue(db.removeSearch(removed.single()).isEmpty())
            val latest = db.recentTerms.first().single()
            db.restoreSearches(removed)
            assertEquals(listOf(latest), db.recentTerms.first())

            db.savePosition(55, path, 700, "download")
            val local = requireNotNull(db.removePosition(0, path))
            assertNull(db.readingPlace(55, path))
            local.undo()
            assertEquals(700, db.position(0, path))
            val second = requireNotNull(db.removePosition(0, path))
            db.savePosition(0, path, 5, "picker")
            second.undo()
            assertEquals(5, db.position(55, path))

            db.savePosition(55, "", 700, "online")
            val all = requireNotNull(db.clearOnlinePositions())
            db.savePosition(55, "", 5, "online")
            all.undo()
            assertEquals(5, db.position(55, ""))
            assertEquals(5, db.position(0, path))
        }
    }

    @Test fun savesOriginalTermsAndRelativeFiltersOnlyOnTheActiveAccount() = runBlocking {
        val query = Query(Feed.SEARCH_NOVELS, "夜空", filters = SearchFilters(
            keywordUsersBucket = 100, durationBucket = "LastWeek", lang = "ja", bodyLengthMin = 600))
        library().use {
            it.markSearch("夜空")
            it.markSearch("星")
            it.removeSearch(it.recentTerms.first().single { row -> row.keyword == "星" })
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
                blockedWorks = setOf("novel:3")).editFilters { it.withUserBlock(42, "artist|one", true) })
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

    @Test fun mixedLegacyBrowseValuesAreRepairedWithoutLosingTheOtherChoices() {
        val old = com.google.gson.Gson().fromJson(
            """{"language":"ja","theme":"dark","mirror":null,"proxyHost":null,"columns":5,"portraitColumns":2,
                "thumbQuality":99,"originalWifiOnly":true,"viewerOrientation":-7,"blockedWorks":[null,"illust:41"],
                "mutedTags":["  Moon ",null],"hideAi":true,"scale":1.25}""", Preferences::class.java,
        ).normalized()
        assertEquals("ja", old.language)
        assertEquals("dark", old.theme)
        assertEquals("", old.mirror)
        assertEquals(0, old.viewerOrientation)
        assertEquals(0, old.thumbQuality)
        assertEquals(setOf("illust:41"), old.blockedWorks)
        assertEquals(listOf("Moon"), old.mutedTags)
        for (metered in listOf(false, true, false)) {
            val view = old.copy(language = "zh-TW").imageDisplay(!metered)
            assertEquals(2, view.resolvedColumns(false))
            assertEquals(5, view.resolvedColumns(true))
            assertEquals(!metered, view.shouldUseOriginalDetail())
        }
        assertEquals(1.25f, old.scale)
        assertTrue(old.hideAi)
        assertEquals(old, old.normalized())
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
            val images = db.storedChanges(history.copy(contentType = "illust"))
            val books = db.storedChanges(history.copy(contentType = "novel"))
            val later = db.storedChanges(Query(Feed.LATER, contentType = "illust"))
            val before = images.value
            val untouched = books.value to later.value
            db.importJson(old)
            val imported = images.value
            assertTrue(imported > before)
            db.importJson(old)
            assertEquals(imported, images.value)
            assertEquals(untouched, books.value to later.value)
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

    @Test fun systemNetworkMirrorFollowsTheDeviceAndCanBeCleared() = runBlocking {
        val mirror = NetworkForm(imageHost = "mirror.example")
        library(0).use { it.save(Preferences().withNetwork(mirror)) }
        library(8).use {
            val saved = it.preferences.value
            assertEquals(mirror, saved.networkForm())
            assertEquals("mirror.example", saved.mirror)
            it.save(saved.withNetwork(NetworkForm()))
        }
        library(0).use { assertEquals(NetworkForm(), it.preferences.value.networkForm()) }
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

    @Test fun downloadAndFilePickerResumeTheSameParsedBookAcrossRestarts() = runBlocking {
        val file = folder.newFile("林间小径.txt").apply { writeText("清晨的森林很安静。\n".repeat(120)) }
        val path = file.toPath().toRealPath().toString()
        val book = work.copy(id = 55, kind = Kind.NOVEL, title = file.nameWithoutExtension)
        val key = DownloadKey("novel", book.id, "txt")
        val download = Destination.Reader(key.id, path, book.title)
        val picker = Destination.Reader(0, path, book.title)
        val document = TxtNovelParser.parse(file.readText())
        assertTrue(document.textLength > 700)
        library().use { db ->
            db.put(Download(key, book, db.owner, "done", 1f, listOf(path)))
            db.savePosition(download.id, download.source, 700, download.title)
        }
        library().use { db ->
            assertEquals(700, db.position(download.id, download.source))
            assertEquals(700, db.position(picker.id, picker.source))
            db.savePosition(picker.id, picker.source, 5, picker.title)
            assertEquals(5, db.position(download.id, download.source))
        }
        library().use { db ->
            assertEquals(5, db.position(download.id, download.source))
            assertEquals(5, db.position(picker.id, picker.source))
            assertEquals(5, db.recentReading().single().offset)
            db.removePosition(picker.id, picker.source)
            assertNull(db.readingPlace(download.id, download.source))
            assertTrue(db.recentReading().isEmpty())
            assertTrue(file.isFile)
        }
    }

    @Test fun recentReadingFindsBothBooksBehindOneHundredMissingFiles() = runBlocking {
        val local = folder.newFile("book.txt").apply { writeText("第一章\n森林里的风。") }
        val offline = folder.newFile("unmounted.txt").apply { writeText("重新挂载的文档") }
        val missing = List(100) { folder.root.resolve("lost-$it.txt") }
        library().use { db ->
            db.savePosition(55, "", 7, "online")
            db.savePosition(0, local.absolutePath, 5, "local")
            missing.forEach { db.savePosition(0, it.absolutePath, 3, it.name) }
            assertEquals(listOf("local", "online"), db.recentReading().map { it.title })
        }
        Files.move(offline.toPath(), missing.last().toPath())
        library().use { db ->
            assertEquals(listOf("lost-99.txt", "local", "online"), db.recentReading().map { it.title })
            assertEquals(3, db.position(0, missing.last().absolutePath))
        }
    }

    @Test fun legacyKeysPickLatestValidRowAndDeleteOnlyThisDocument() = runBlocking {
        val file = folder.newFile("old.txt").apply { writeText("从前有一座森林。".repeat(120)) }
        val source = file.absolutePath
        val stamp = file.lastModified()
        val image = DownloadKey("illust", 55, "original").imageSource
        library().use { db ->
            db.savePosition(55, "", 99, "online")
            db.savePosition(55, image, 4, "image")
        }
        database {
            update("""INSERT INTO positions(id,source,offset,title,stamp,percentage,series,chapter)
                VALUES(55,?,700,'download',?,70,88,7),(0,?,5,'picker',?,1,88,1)""", source, stamp, source, stamp)
        }
        val picker = ReadingPlace(55, source, 5, "picker", 1, seriesId = 88, chapterOrder = 1)
        val download = ReadingPlace(55, source, 700, "download", 70, seriesId = 88, chapterOrder = 7)
        library().use { db ->
            assertEquals(picker, db.readingPlace(55, source))
            assertEquals(picker, db.readingPlace(0, source))
            db.clearOnlinePositions()
            assertEquals(listOf(picker), db.recentReading())
            assertEquals(4, db.position(55, image))
        }
        database {
            assertEquals(2, query("SELECT id FROM positions WHERE source=?", source) { it.getLong(1) }.size)
            update("UPDATE positions SET stamp=? WHERE id=55 AND source=?", stamp + 1, source)
        }
        library().use { db ->
            assertEquals(download, db.readingPlace(0, source))
            assertEquals(listOf(download), db.recentReading())
        }
        database { update("UPDATE positions SET offset=-1, stamp=? WHERE id=0 AND source=?", stamp + 2, source) }
        library().use { db ->
            assertEquals(download, db.readingPlace(0, source))
            assertEquals(listOf(download), db.recentReading())
            db.removePosition(55, source)
            assertNull(db.readingPlace(0, source))
            assertEquals(4, db.position(55, image))
        }
        database { assertTrue(query("SELECT id FROM positions WHERE source=?", source) { it.getLong(1) }.isEmpty()) }
    }

    @Test fun matchingUsesTheWholePathWithinOneAccountAndRejectsConflictingIds() = runBlocking {
        val first = folder.newFile("book.txt").apply { writeText("第一本小说") }.absolutePath
        val other = folder.newFolder("copies").resolve("book.txt").apply { writeText("另一本小说") }.absolutePath
        val markdown = folder.newFile("book.md").apply { writeText("# 第一章\n第一本小说") }.absolutePath
        val book = work.copy(id = 55, kind = Kind.NOVEL)
        val download = Download(DownloadKey("novel", 55, "txt"), book, 1, "done", 1f, listOf(first))
        val conflicting = download.copy(key = download.key.copy(id = 66), work = book.copy(id = 66))
        library().use { db ->
            db.put(download)
            db.put(conflicting.copy(state = "running"))
            db.savePosition(0, first, 1, "first")
            db.savePosition(0, other, 2, "other")
            db.savePosition(55, markdown, 3, "markdown")
            db.savePosition(55, "", 4, "online")
            assertEquals(1, db.position(55, first))
            assertEquals(2, db.position(0, other))
            assertEquals(3, db.position(0, markdown))
            assertEquals(4, db.position(55, ""))
            assertEquals(4, db.recentReading().size)
            db.put(conflicting)
            db.savePosition(66, first, 2, "different")
            assertNull(db.readingPlace(0, first))
            db.savePosition(0, first, 3, "unconfirmed")
            assertEquals(3, db.position(0, first))
            assertEquals(2, db.position(66, first))
            assertEquals(1, db.position(55, first))
            db.removePosition(0, first)
            db.remove(download.key)
            assertEquals(2, db.position(0, first))
            db.removePosition(0, first)
            assertNull(db.readingPlace(66, first))
            assertEquals(1, db.position(55, first))
            assertEquals(3, db.position(0, markdown))
            assertEquals(2, db.position(0, other))
        }
        library(0).use { db ->
            assertNull(db.readingPlace(0, other))
            db.savePosition(0, other, 1, "guest")
        }
        library().use { db -> assertEquals(2, db.position(0, other)) }
    }

    @Test fun removedDownloadStillHasOneWritablePositionForItsFile() = runBlocking {
        val file = folder.newFile("unlisted.txt").apply { writeText("月光照进窗。".repeat(160)) }
        val source = file.absolutePath
        library().use { db ->
            val key = DownloadKey("novel", 55, "txt")
            db.put(Download(key, work.copy(id = 55, kind = Kind.NOVEL), 1, "done", 1f, listOf(source)))
            db.savePosition(55, source, 700, "chapter")
            db.remove(key)
        }
        val offline = Files.move(file.toPath(), file.toPath().resolveSibling("temporarily-offline.txt"))
        library().use { db ->
            assertTrue(db.recentReading().isEmpty())
            assertEquals(700, db.position(55, source))
        }
        Files.move(offline, file.toPath())
        library().use { db ->
            assertEquals(700, db.position(0, source))
            db.savePosition(0, source, 5, "picker")
            db.savePosition(55, source, 40, "chapter")
            db.savePosition(0, source, 9, "last")
            assertEquals(9, db.position(55, source))
            assertEquals(ReadingPlace(55, source, 9, "last"), db.recentReading().single())
        }
        database {
            assertEquals(listOf(55L), query("SELECT id FROM positions WHERE source=?", source) { it.getLong(1) })
        }
    }

    @Test fun onlyRestorableDownloadsCanClaimPickedBookPositions() = runBlocking {
        val gson = com.google.gson.Gson()
        val expected = mutableMapOf<String, Long>()
        val payloads = mutableListOf<String>()
        library().use { }
        database {
            val cases = listOf("none", "valid", "legacy", "id", "scope", "format", "type", "work", "owner", "kind")
            for ((index, field) in cases.withIndex()) {
                val id = 71L + index
                val path = folder.newFile("$field.md").absolutePath
                expected[path] = if (field == "valid" || field == "legacy") id else 0L
                if (field == "none") continue
                val key = DownloadKey("novel", id, "md")
                val book = work.copy(id = id, kind = Kind.NOVEL)
                val json = gson.toJsonTree(Download(key, book, 1, "done", 1f, listOf(path))).asJsonObject
                val stored = json.getAsJsonObject("key")
                when (field) {
                    "legacy" -> stored.remove("scope")
                    "id" -> stored.addProperty("id", 99)
                    "scope", "format", "type" -> stored.addProperty(field, "wrong")
                    "work" -> json.getAsJsonObject("work").addProperty("id", 99)
                    "owner" -> json.addProperty("owner", 2)
                    "kind" -> json.getAsJsonObject("work").remove("kind")
                }
                payloads += json.toString()
                update("INSERT INTO downloads VALUES('novel',?,'md','',1,?)", id, payloads.last())
            }
        }
        library().use { db ->
            assertEquals(expected.values.filter { it > 0 }.toSet(), db.queue().map { it.key.id }.toSet())
            for (path in expected.keys) db.savePosition(0, path, 7, "手选文件")
            db.flushPositions()
        }
        database {
            assertEquals(payloads, query("SELECT payload FROM downloads ORDER BY id") { it.getString(1) })
            assertEquals(expected, query("SELECT source,id FROM positions WHERE offset=7") {
                it.getString(1) to it.getLong(2)
            }.toMap())
        }
        library().use { db ->
            for ((path, id) in expected) assertEquals(path, id, db.readingPlace(0, path)?.novelId)
        }
    }

    @Test fun cachedPickerAliasStopsWhenAnotherConnectionChangesDownloadIdentity() = runBlocking {
        val path = folder.newFile("partial.md").absolutePath
        val key = DownloadKey("series", 55, "md", "chapters:8,9")
        val book = work.copy(id = 55, kind = Kind.NOVEL, seriesId = 55)
        val chapters = listOf(Chapter(8, "甲", 1), Chapter(9, "乙", 2))
        library().use { db ->
            db.put(Download(key, book, 1, "done", 1f, listOf(path), chapters = chapters))
            database { update("UPDATE downloads SET payload=json_remove(payload,'$.key.scope')") }
            assertEquals(key, db.queue().single().key)
            db.savePosition(55, path, 12, "旧下载")
            assertEquals(12, db.position(0, path))
            database { update("UPDATE downloads SET payload=json_set(payload,'$.work.id',77)") }
            assertTrue(db.queue().isEmpty())
            db.savePosition(0, path, 7, "手选文件")
            assertEquals(0L, db.readingPlace(0, path)?.novelId)
            assertEquals(7, db.position(0, path))
            db.removePosition(0, path)
            assertNull(db.readingPlace(0, path))
            assertEquals(12, db.position(55, path))
        }
    }

    @Test fun replacingADownloadAtTheSamePathDoesNotResumeThePreviousBook() = runBlocking {
        val file = folder.newFile("edition.txt").apply { writeText("原来的书".repeat(100)) }
        val source = file.absolutePath
        Files.setLastModifiedTime(file.toPath(), FileTime.fromMillis(1_000))
        library().use { db ->
            db.put(Download(DownloadKey("novel", 55, "txt"), work.copy(id = 55, kind = Kind.NOVEL),
                1, "done", 1f, listOf(source)))
            db.savePosition(55, source, 123, "older")
        }
        database {
            update("UPDATE positions SET stamp=2000 WHERE source=?", source)
            update("INSERT INTO positions(id,source,offset,title,stamp) VALUES(0,?,42,'old picker',2001)", source)
        }
        file.writeText("另一本文档".repeat(100))
        library().use { db ->
            assertNull(db.readingPlace(0, source))
            assertNull(db.readingPlace(55, source))
            assertTrue(db.recentReading().isEmpty())
            db.savePosition(0, source, 5, "newer")
            assertEquals(5, db.position(0, source))
            assertNull(db.readingPlace(55, source))
            db.removePosition(0, source)
        }
        database {
            assertEquals(listOf(123), query("SELECT offset FROM positions WHERE source=?", source) { it.getInt(1) })
        }
    }

    @Test fun pickerOnlyProgressIsHiddenWhenThePathContainsANewerBook() = runBlocking {
        val file = folder.newFile("external.txt").apply { writeText("原书的正文。".repeat(20)) }
        val source = file.absolutePath
        Files.setLastModifiedTime(file.toPath(), FileTime.fromMillis(1_000))
        library().use { db -> db.savePosition(0, source, 42, "original") }
        database { update("UPDATE positions SET stamp=2000 WHERE source=?", source) }
        library().use { db -> assertEquals(42, db.position(0, source)) }
        val original = Files.move(file.toPath(), file.toPath().resolveSibling("original.txt"))
        file.writeText("另一部作品。".repeat(20))
        library().use { db ->
            assertNull(db.readingPlace(0, source))
            assertTrue(db.recentReading().isEmpty())
        }
        Files.move(file.toPath(), file.toPath().resolveSibling("replacement.txt"))
        Files.move(original, file.toPath())
        library().use { db -> assertEquals(42, db.recentReading().single().offset) }
    }

    @Test fun equalTimestampsPageByRowIdAndStopAtTwentyReadableEntries() = runBlocking {
        library().close()
        database {
            transaction {
                repeat(121) { index ->
                    update("INSERT INTO positions(id,source,offset,title,stamp) VALUES(0,?,?,?,88)",
                        folder.root.resolve("$index.txt").absolutePath, index, "$index")
                }
            }
        }
        val checked = mutableListOf<Int>()
        DesktopLibrary(folder.root.toPath(), 1) { path ->
            val index = java.io.File(path).nameWithoutExtension.toInt()
            checked.add(index)
            if (index <= 20) 1L else null
        }.use { db ->
            val entries = db.recentReading()
            assertEquals((20 downTo 1).toList(), entries.map { it.offset })
            assertEquals((120 downTo 1).toList(), checked)
        }
    }

    @Test fun cancellingAFileCheckLeavesTheDatabaseAvailableAndKeepsProgress() = runBlocking {
        val source = folder.root.resolve("mount.txt").absolutePath
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        DesktopLibrary(folder.root.toPath(), 1) {
            if (started.complete(Unit)) release.await(15, TimeUnit.SECONDS)
            null
        }.use { db ->
            db.savePosition(0, source, 42, "mount")
            val reader = async { db.recentReading() }
            try {
                withTimeout(5_000) {
                    started.await()
                    db.markSearch("while checking files")
                    reader.cancelAndJoin()
                }
                assertTrue(reader.isCancelled)
                assertEquals(listOf("while checking files"), db.recentSearches())
                assertEquals(42, db.position(0, source))
            } finally {
                release.countDown()
            }
        }
    }

    @Test fun slowFileCheckCannotReplayAnOlderSaveAfterAnotherFlush() = runBlocking {
        val file = folder.newFile("concurrent.txt").apply { writeText("一行文字。".repeat(160)) }
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        DesktopLibrary(folder.root.toPath(), 1) {
            if (started.complete(Unit)) release.await(15, TimeUnit.SECONDS)
            file.lastModified()
        }.use { db ->
            db.put(Download(DownloadKey("novel", 55, "txt"), work.copy(id = 55, kind = Kind.NOVEL),
                1, "done", 1f, listOf(file.absolutePath)))
            db.savePosition(0, file.absolutePath, 700, "first")
            val slow = async { db.flushPositions() }
            try {
                withTimeout(5_000) {
                    started.await()
                    db.savePosition(0, file.absolutePath, 5, "last")
                    db.flushPositions()
                }
            } finally {
                release.countDown()
            }
            slow.await()
        }
        library().use { db ->
            assertEquals(5, db.position(55, file.absolutePath))
            assertEquals("last", db.recentReading().single().title)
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

    @Test fun previewConfirmationSkipsExpiredDataReplacedByAnotherConnection() = runBlocking {
        library().use { db ->
            val url = "https://i.pximg.net/img-master/a.jpg"
            val path = folder.root.toPath().resolve("accounts/1/previews.db")
            DesktopPreviews(path) { 1L }.use { other ->
                other.resize(32)
                other.write(url, ByteArray(8), other.generation)
                val before = db.storageUsage()
                assertEquals(8L, before.reclaimable)
                assertEquals(8L, before.cacheBytes)
                assertEquals(0L, before.cache)
                other.write(url, ByteArray(8) { 1 }, other.generation)
                assertEquals(0L, db.cleanUnused(before))
                assertEquals(8L, db.previewBytes())
                val first = db.storageUsage()
                val second = db.storageUsage()
                assertEquals(0L, db.cleanUnused(first))
                assertEquals(8L, db.cleanUnused(second))
                assertEquals(0L, db.cleanUnused(second))
                assertEquals(0L, db.previewBytes())
            }
        }
    }

    @Test fun interruptedPreviewCleanupKeepsBytesAndCanBeRetriedWithANewQuota() = runBlocking {
        val path = folder.root.toPath().resolve("preview.db")
        var now = 0L
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        var wait = false
        DesktopPreviews(path) {
            if (wait) {
                started.countDown()
                check(resume.await(10, TimeUnit.SECONDS))
            }
            now
        }.use { cache ->
            cache.resize(20L)
            val base = "https://i.pximg.net/img-master"
            cache.write("$base/a.jpg", ByteArray(8), cache.generation)
            now += 31L * 86_400_000
            wait = true
            val cleanup = async(kotlinx.coroutines.Dispatchers.IO) { cache.clear(onlyExpired = true) }
            try {
                assertTrue(started.await(10, TimeUnit.SECONDS))
                cleanup.cancel()
            } finally {
                resume.countDown()
            }
            cleanup.join()
            wait = false
            assertEquals(8L to 8L, cache.usage())
            cache.resize(12L)
            cache.write("$base/b.jpg", ByteArray(4), cache.generation)
            assertEquals(8L, cache.clear(onlyExpired = true))
            assertEquals(4L to 0L, cache.usage())
            cache.write("$base/c.jpg", ByteArray(8), cache.generation)
            assertEquals(12L, cache.usage().first)
        }
    }

    @Test fun cancelledPreviewWriteRollsBackEvictionAndKeepsPendingHits() = runBlocking {
        val path = folder.root.toPath().resolve("preview.db")
        val kept = "https://i.pximg.net/img-master/kept.jpg"
        val late = "https://i.pximg.net/img-master/late.jpg"
        var time = 1L
        var cancel: kotlinx.coroutines.Job? = null
        DesktopPreviews(path) {
            cancel?.cancel()
            time
        }.use { cache ->
            cache.resize(4)
            cache.write(kept, ByteArray(4), cache.generation)
            time++
            assertNotNull(cache.read(kept))
            // 时钟在写事务内调用，这时旧命中已经刷入同一个事务。
            val write = async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                cache.write(late, ByteArray(3), cache.generation)
            }
            cancel = write
            write.join()
            cancel = null
            assertTrue(write.isCancelled)
            DriverManager.getConnection("jdbc:sqlite:$path").use { db ->
                fun hits() = db.query("SELECT used FROM preview") { it.getLong(1) }
                assertEquals(listOf(1L), hits())
                assertEquals(4L, cache.usage().first)
                assertEquals(listOf(2L), hits())
            }
        }
        DesktopPreviews(path).use { reopened ->
            assertArrayEquals(ByteArray(4), reopened.read(kept))
            assertNull(reopened.read(late))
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

    @Test fun previewJournalKeepsFullVacuumAndOldRowsAcrossConcurrentReads() = runBlocking {
        val path = folder.root.toPath().resolve("preview.db")
        val url = "https://i.pximg.net/img-master/a.jpg"
        fun open() = DriverManager.getConnection("jdbc:sqlite:$path")
        DesktopPreviews(path).use { cache ->
            cache.resize(8)
            cache.write(url, byteArrayOf(1), cache.generation)
        }
        open().use { db ->
            assertEquals(1, db.query("PRAGMA auto_vacuum") { it.getInt(1) }.single())
            assertEquals("delete", db.query("PRAGMA journal_mode=DELETE") { it.getString(1) }.single())
            // 老库在其他读事务结束前无法切换日志，但已有图片仍可读取。
            db.autoCommit = false
            assertEquals(1, db.query("SELECT count(*) FROM preview") { it.getInt(1) }.single())
            DesktopPreviews(path).use { cache ->
                assertArrayEquals(byteArrayOf(1), cache.read(url))
                db.rollback()
            }
        }
        DesktopPreviews(path).use { cache ->
            cache.resize(8)
            assertArrayEquals(byteArrayOf(1), cache.read(url))
            open().use { reader ->
                assertEquals("wal", reader.query("PRAGMA journal_mode") { it.getString(1) }.single())
                fun value() = reader.query("SELECT payload FROM preview") { it.getBytes(1) }.single()
                reader.autoCommit = false
                assertArrayEquals(byteArrayOf(1), value())
                cache.write(url, byteArrayOf(2), cache.generation)
                assertArrayEquals(byteArrayOf(1), value())
                reader.commit()
                assertArrayEquals(byteArrayOf(2), value())
            }
        }
        assertFalse(Files.exists(path.resolveSibling("preview.db-wal")))
        open().use { db ->
            assertEquals("ok", db.query("PRAGMA quick_check") { it.getString(1) }.single())
            assertEquals(1, db.query("PRAGMA auto_vacuum") { it.getInt(1) }.single())
        }
    }

    @Test fun explicitPreviewCleanupReleasesDiskBeforeClosingTheLibrary() = runBlocking {
        val path = folder.root.toPath().resolve("preview.db")
        val wal = path.resolveSibling("preview.db-wal").toFile()
        val image = ByteArray(256 * 1024)
        val base = "https://i.pximg.net/img-master"
        fun diskBytes() = Files.size(path) + wal.length()
        DesktopPreviews(path) { 1L }.use { cache ->
            cache.resize(4L * image.size)
            for (id in 1..4) cache.write("$base/$id.jpg", image, cache.generation)
            assertTrue(diskBytes() >= 4L * image.size)
            cache.resize(image.size.toLong())
            assertArrayEquals(image, cache.read("$base/4.jpg"))
            assertTrue(diskBytes() < 2L * image.size)
            assertEquals(image.size.toLong(), cache.clear(false))
            assertTrue(diskBytes() < image.size)
        }
    }

    @Test fun previewReplacementsAndReopenKeepExactBytesAndTieOrder() = runBlocking {
        val path = folder.root.toPath().resolve("preview.db")
        val base = "https://i.pximg.net/img-master"
        suspend fun DesktopPreviews.put(id: Int, size: Int) =
            write("$base/$id.jpg", ByteArray(size) { id.toByte() }, generation)
        DesktopPreviews(path) { 1L }.use { db ->
            db.resize(12)
            db.put(1, 4)
            db.put(2, 4)
            db.put(3, 3)
            db.put(2, 1)
            db.put(4, 4)
            assertNotNull(db.read("$base/1.jpg"))
            // 时间戳相同时，替换后的 2 号排在 3 号之后。4 号变大只淘汰最早的两条。
            db.put(4, 9)
            assertNull(db.read("$base/1.jpg"))
            assertNull(db.read("$base/3.jpg"))
            assertArrayEquals(byteArrayOf(2), db.read("$base/2.jpg"))
            assertEquals(10L, db.usage().first)
        }
        DesktopPreviews(path) { 2L }.use { db ->
            db.resize(9)
            assertNull(db.read("$base/2.jpg"))
            assertArrayEquals(ByteArray(9) { 4 }, db.read("$base/4.jpg"))
            db.put(5, 10)
            assertNull(db.read("$base/5.jpg"))
            db.put(6, 5)
            assertNull(db.read("$base/4.jpg"))
            assertEquals(5L, db.clear(onlyExpired = false))
            db.put(7, 9)
            assertArrayEquals(ByteArray(9) { 7 }, db.read("$base/7.jpg"))
        }
    }

    @Test fun previewUsageSurvivesFailedEvictionAndAnotherConnection() = runBlocking {
        val path = folder.root.toPath().resolve("preview.db")
        val base = "https://i.pximg.net/img-master"
        val raw = byteArrayOf(1, 2, 3, 4)
        DesktopPreviews(path) { 1L }.use { first ->
            first.resize(8)
            first.write("$base/a.jpg", raw, first.generation)
            DesktopPreviews(path) { 2L }.use { second ->
                second.resize(8)
                second.write("$base/b.jpg", raw, second.generation)
                first.write("$base/c.jpg", raw, first.generation)
                assertNull(first.read("$base/a.jpg"))
                assertArrayEquals(raw, first.read("$base/b.jpg"))
                assertArrayEquals(raw, first.read("$base/c.jpg"))
            }
            DriverManager.getConnection("jdbc:sqlite:$path").use {
                it.update("""CREATE TRIGGER fail_trim BEFORE DELETE ON preview
                    WHEN EXISTS(SELECT 1 FROM preview WHERE length(payload)=5)
                    BEGIN SELECT RAISE(ABORT,'failed trim'); END""")
            }
            first.write("$base/d.jpg", ByteArray(5), first.generation)
            assertNull(first.read("$base/d.jpg"))
            assertArrayEquals(raw, first.read("$base/b.jpg"))
            assertArrayEquals(raw, first.read("$base/c.jpg"))
            first.write("$base/e.jpg", raw, first.generation)
            assertNull(first.read("$base/b.jpg"))
            assertArrayEquals(raw, first.read("$base/c.jpg"))
            assertArrayEquals(raw, first.read("$base/e.jpg"))
            assertEquals(8L, first.usage().first)
        }
    }

    @Test fun bufferedHitsGuideOtherConnectionAndNeverCrossClearOrReplacement() = runBlocking {
        val path = folder.root.toPath().resolve("preview.db")
        val base = "https://i.pximg.net/img-master"
        var time = 1L
        DesktopPreviews(path) { time }.use { first ->
            first.resize(8)
            first.write("$base/a.jpg", ByteArray(4), first.generation)
            first.write("$base/b.jpg", ByteArray(4), first.generation)
            DesktopPreviews(path) { time }.use { second ->
                time++
                assertNotNull(first.read("$base/a.jpg"))
                second.resize(4)
                assertNull(first.read("$base/b.jpg"))
                time += 31L * 86_400_000
                val scan = second.inspect()
                assertEquals(4L, scan.expired)
                assertNotNull(first.read("$base/a.jpg"))
                assertEquals(0L, second.clear(true, scan))
                assertNotNull(first.read("$base/a.jpg"))
                assertEquals(4L, second.clear(false))
                time = 1L
                second.write("$base/a.jpg", ByteArray(4) { 1 }, second.generation)
            }
        }
        DesktopPreviews(path) { time + 31L * 86_400_000 }.use { reopened ->
            assertEquals(4L, reopened.usage().second)
            assertArrayEquals(ByteArray(4) { 1 }, reopened.read("$base/a.jpg"))
        }
        DesktopPreviews(path) { time + 31L * 86_400_000 }.use { reopened ->
            assertEquals(0L, reopened.usage().second)
        }
    }

    @Test fun bufferedHitSurvivesRollbackAndCannotOverrideANewerExternalUse() = runBlocking {
        val path = folder.root.toPath().resolve("preview.db")
        val url = "https://i.pximg.net/img-master/a.jpg"
        var time = 1L
        DesktopPreviews(path) { time }.use { cache ->
            cache.resize(8)
            cache.write(url, ByteArray(4), cache.generation)
            DriverManager.getConnection("jdbc:sqlite:$path").use { sql ->
                sql.update("""CREATE TRIGGER fail_insert BEFORE INSERT ON preview
                    BEGIN SELECT RAISE(ABORT,'failed insert'); END""")
                time = 2L
                assertNotNull(cache.read(url))
                time = 3L
                assertNotNull(cache.read(url))
                cache.write(url, ByteArray(2), cache.generation)
                fun used() = sql.query("SELECT used FROM preview") { it.getLong(1) }.single()
                assertEquals(1L, used())
                assertEquals(4L, cache.usage().first)
                assertEquals(3L, used())
                time = 4L
                assertNotNull(cache.read(url))
                sql.update("UPDATE preview SET used=5")
                cache.resize(4)
                assertEquals(5L, used())
            }
        }
    }

    @Test fun previewCleanupAndConcurrentWritesRespectCapacity() = runBlocking {
        var time = 0L
        val base = "https://i.pximg.net/img-master"
        val raw = byteArrayOf(1, 2, 3, 4)
        DesktopPreviews(folder.root.toPath().resolve("preview.db")) { time }.use { db ->
            db.resize(16)
            (1..32).map { id -> async { db.write("$base/$id.jpg", raw, db.generation) } }.forEach { it.await() }
            val live = (1..32).filter { db.read("$base/$it.jpg") != null }
            assertEquals(4, live.size)
            time += 31L * 86_400_000
            val kept = "$base/${live.first()}.jpg"
            assertArrayEquals(raw, db.read(kept))
            assertEquals(12L, db.clear(onlyExpired = true))
            db.write("$base/new.jpg", ByteArray(12), db.generation)
            assertArrayEquals(raw, db.read(kept))
            assertEquals(16L to 0L, db.usage())
        }
    }

    @Test fun oldDownloadRestoresStoredScopeAndKeepsMissingPageSlotsWithoutRewriting() = runBlocking {
        val key = DownloadKey("illust", work.id, "original", "1")
        val raw = """{"key":{"type":"illust","id":11,"format":"original"},"owner":1,"state":"running",
            "work":{"id":11,"kind":"ILLUST","pageCount":3,"pages":[null,"large",null],
            "originals":["one",null,"three"]}}"""
        library().use { it.put(Download(key, work, 1, "running", 0f)) }
        database { update("UPDATE downloads SET payload=?", raw) }
        library().use { db ->
            val row = db.queue().single()
            assertEquals(key, row.key)
            assertTrue(row.validTarget())
            assertTrue(row.files.isEmpty())
            assertEquals("", row.work.copy().title)
            assertEquals(Creator(0, ""), row.work.creator)
            assertEquals(listOf("", "large", ""), row.work.pages)
            assertEquals(listOf("one", "", "three"), row.work.originals)
        }
        database { assertEquals(raw, query("SELECT payload FROM downloads") { it.getString(1) }.single()) }
    }

    @Test fun oldDownloadKeepsPublishedFilePositionsAndIgnoresNonFiniteProgress() = runBlocking {
        val key = DownloadKey("illust", work.id, "original")
        library().use { it.put(Download(key, work, 1, "failed", 0f)) }
        val raw = """{"key":{"type":"illust","id":11,"format":"original"},"owner":1,"state":"failed",
            "work":{"id":11,"kind":"ILLUST","pageCount":3},"progress":"NaN","files":["a",null,"c"]}"""
        database { update("UPDATE downloads SET payload=?", raw) }
        library().use { db ->
            val row = db.queue().single()
            assertEquals(listOf("a", "", "c"), row.files)
            assertEquals(0f, row.progress, 0f)
            assertTrue(row.downloadRow(emptyList()).canRetry)
        }
    }

    @Test fun downloadPayloadCannotRedirectAStoredKeyOrOwnerDuringRestore() = runBlocking {
        val key = DownloadKey("illust", work.id, "original", "1")
        val row = Download(key, work.copy(pageCount = 3), 1, "queued", 0f)
        val gson = com.google.gson.Gson()
        library().use { db ->
            db.put(row)
            for (other in listOf(
                row.copy(key = key.copy(scope = "")),
                row.copy(key = key.copy(id = 42), work = row.work.copy(id = 42)),
                row.copy(key = key.copy(format = "gif")),
                row.copy(key = key.copy(type = "novel")),
                row.copy(work = row.work.copy(id = 42)),
                row.copy(owner = 2),
            )) {
                val raw = gson.toJson(other)
                database { update("UPDATE downloads SET payload=?", raw) }
                assertTrue(db.queue().isEmpty())
                database { assertEquals(raw, query("SELECT payload FROM downloads") { it.getString(1) }.single()) }
            }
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

private suspend fun DesktopLibrary.recentSearches() = recentTerms.first().map { it.keyword }

private fun Preferences.imageDisplay(unmetered: Boolean) = settings.display.copy(isUnmeteredNetwork = unmetered)
